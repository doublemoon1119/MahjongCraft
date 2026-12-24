package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandGroup
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanResult
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.pungFanOptions
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.sequenceFanOptions
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.withoutExcludedFans
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape.GuobiaoHandGroup
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape.GuobiaoWaitCounter
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape.GuobiaoWinCompletion
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape.GuobiaoWinningShape
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape.GuobiaoWinningShapeFinder
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileFaces
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes

/**
 * 判斷國標麻將的和牌並計番，從全部拆法與計法中選出番數最高的結果。
 *
 * @property minimumFan 起和番數，不含花牌。
 */
class GuobiaoHandValueCalculator(
    private val minimumFan: Int = DEFAULT_MINIMUM_FAN,
) : HandValueCalculator<GuobiaoHandValueContext, GuobiaoHandValueResult> {
    init {
        require(minimumFan >= 0) { "Minimum fan must not be negative" }
    }

    override fun calculate(context: GuobiaoHandValueContext): GuobiaoHandValueResult {
        val invalid = GuobiaoHandValueResult(isWinningHand = false, fanResults = emptyList(), shape = null)
        if (!hasValidTiles(context) || !hasValidSituation(context)) return invalid
        val exposedGroups = context.hand.melds.map { groupOf(it) ?: return invalid }
        val standingTiles = context.hand.standingTiles.map { it.tile }
        val shapes = GuobiaoWinningShapeFinder.find(
            standingTiles = standingTiles,
            winningTile = context.winningTile,
            exposedGroups = exposedGroups,
            isTsumo = context.isTsumo,
        )
        if (shapes.isEmpty()) return invalid
        val hasSingleWait = GuobiaoWaitCounter.count(standingTiles, exposedGroups.size) == 1
        val (shape, fans) = shapes.flatMap { shape ->
            fanOptions(context, shape, hasSingleWait).map { shape to withoutExcludedFans(it).sorted() }
        }.maxWith(READING_ORDER)
        val scoredFans = fans.ifEmpty { listOf(GuobiaoFanType.ChickenHand) } + context.flowers.map { GuobiaoFanType.FlowerTile }
        val result = GuobiaoHandValueResult(
            isWinningHand = false,
            fanResults = scoredFans.groupingBy { it }.eachCount().map { (type, count) -> GuobiaoFanResult(type, count) },
            shape = shape,
        )
        return result.copy(isWinningHand = result.qualifyingFan >= minimumFan)
    }

    /**
     * 檢查牌種、每種牌的張數與花牌是否合理。
     *
     * @param context 計番輸入。
     * @return 牌面資料可用於計番時為 true。
     */
    private fun hasValidTiles(context: GuobiaoHandValueContext): Boolean {
        val tiles = allTiles(context)
        return tiles.none { it is Tile.Extension } &&
            tiles.groupingBy { it }.eachCount().values.all { it <= 4 } &&
            context.flowers.all(GuobiaoTileTypes::isFlower) &&
            context.flowers.toSet().size == context.flowers.size
    }

    /**
     * 檢查和牌情境之間有沒有矛盾。
     *
     * @param context 計番輸入。
     * @return 情境可能同時成立時為 true。
     */
    private fun hasValidSituation(context: GuobiaoHandValueContext): Boolean {
        val situation = context.situation
        return when {
            situation.isReplacementWin && !(context.isTsumo && context.hand.melds.any(::isKong)) -> false
            // 最後一張牌不能開槓，搶槓和不會與最後一張牌同時成立。
            situation.isRobbingKong && (context.isTsumo || situation.isLastWallTile) -> false
            // 加槓的玩家已有另外三張，和牌的玩家不會再有同一種牌。
            situation.isRobbingKong && context.hand.allTiles.any { it.tile == context.winningTile } -> false
            situation.isLastOfItsKind && context.hand.standingTiles.any { it.tile == context.winningTile } -> false
            else -> true
        }
    }

    /**
     * 將副露轉為一副牌。
     *
     * @param meld 已宣告的副露。
     * @return 對應的一副牌。副露內容與種類不符時為 null。
     */
    private fun groupOf(meld: Meld): GuobiaoHandGroup? {
        val tiles = meld.tiles.map { it.tile }.sortedBy(GuobiaoTileFaces::indexOf)
        val isKong = isKong(meld)
        val first = tiles.firstOrNull() ?: return null
        val group = when {
            meld.type == MeldType.Chi -> (first as? Tile.Numeric)?.takeIf { it.value <= 7 }
                ?.let(StandardHandGroup::Sequence)
                ?.takeIf { it.tiles == tiles }
            isKong || meld.type == MeldType.Pon -> StandardHandGroup.Triplet(first)
                .takeIf { tiles.size == (if (isKong) 4 else 3) && tiles.toSet().size == 1 }
            else -> null
        } ?: return null
        return GuobiaoHandGroup(
            group = group,
            isKong = isKong,
            isConcealed = meld.type == MeldType.ClosedKan,
        )
    }

    /**
     * 判斷副露是否為槓。
     *
     * @param meld 已宣告的副露。
     * @return 是明槓、暗槓或加槓時為 true。
     */
    private fun isKong(meld: Meld): Boolean = meld.type == MeldType.OpenKan || meld.type == MeldType.ClosedKan || meld.type == MeldType.AddedKan

    /**
     * 列出一種拆法的全部計法，尚未移除不可同時計入的番種。
     *
     * @param context 計番輸入。
     * @param shape 和牌拆法。
     * @param hasSingleWait 牌型上是否只聽一種牌。
     * @return 每種計法成立的番種，重複成立時重複列出。不含花牌與無番和。
     */
    private fun fanOptions(
        context: GuobiaoHandValueContext,
        shape: GuobiaoWinningShape,
        hasSingleWait: Boolean,
    ): List<List<GuobiaoFanType>> {
        val shapeOptions = when (shape) {
            GuobiaoWinningShape.SevenPairs -> listOf(sevenPairsFans(allTiles(context)))
            GuobiaoWinningShape.ThirteenOrphans -> listOf(listOf(GuobiaoFanType.ThirteenOrphans))
            GuobiaoWinningShape.HonorsAndKnittedTiles -> listOf(honorsAndKnittedFans(allTiles(context)))
            is GuobiaoWinningShape.Grouped -> groupedFanOptions(context, shape, hasSingleWait)
        }
        return shapeOptions.map { it + situationFans(context, it) }
    }

    /**
     * 計算七對與連七對。
     *
     * @param tiles 包含和牌張的十四張牌。
     * @return 成立的番種。
     */
    private fun sevenPairsFans(tiles: List<Tile>): List<GuobiaoFanType> = buildList {
        add(GuobiaoFanType.SevenPairs)
        val numbers = tiles.toSet().filterIsInstance<Tile.Numeric>()
        val isShifted = numbers.size == 7 && numbers.map { it.suit }.toSet().size == 1 && numbers.maxOf { it.value } - numbers.minOf { it.value } == 6
        if (isShifted) add(GuobiaoFanType.SevenShiftedPairs)
        addAll(tileSetFans(tiles))
        repeat(fourOfAKindCount(tiles)) { add(GuobiaoFanType.TileHog) }
    }

    /**
     * 計算全不靠與七星不靠。全不靠的數牌正好是一整組組合龍時另計組合龍。
     *
     * @param tiles 包含和牌張的十四張牌。
     * @return 成立的番種。
     */
    private fun honorsAndKnittedFans(tiles: List<Tile>): List<GuobiaoFanType> = when {
        tiles.containsAll(GuobiaoTileFaces.HONORS) -> listOf(GuobiaoFanType.GreaterHonorsAndKnittedTiles)
        GuobiaoTileFaces.KNITTED_STRAIGHTS.any(tiles::containsAll) ->
            listOf(GuobiaoFanType.LesserHonorsAndKnittedTiles, GuobiaoFanType.KnittedStraight)
        else -> listOf(GuobiaoFanType.LesserHonorsAndKnittedTiles)
    }

    /**
     * 計算四副牌加雀頭或組合龍的番種。
     *
     * @param context 計番輸入。
     * @param shape 和牌拆法。
     * @param hasSingleWait 牌型上是否只聽一種牌。
     * @return 每種計法成立的番種。
     */
    private fun groupedFanOptions(
        context: GuobiaoHandValueContext,
        shape: GuobiaoWinningShape.Grouped,
        hasSingleWait: Boolean,
    ): List<List<GuobiaoFanType>> {
        val tiles = allTiles(context)
        val starts = shape.groups.mapNotNull { (it.group as? StandardHandGroup.Sequence)?.first }
        val pungs = shape.groups.mapNotNull { (it.group as? StandardHandGroup.Triplet)?.tile }
        val kongTiles = shape.groups.filter { it.isKong }.map { it.group.tiles.first() }.toSet()
        val setFans = tileSetFans(tiles)
        val commonFans = buildList {
            addAll(setFans)
            if (shape.knittedStraight.isNotEmpty()) add(GuobiaoFanType.KnittedStraight) else addAll(everyGroupFans(shape))
            if (pungs.isEmpty() && shape.pair is Tile.Numeric) add(GuobiaoFanType.AllChows)
            val isNineGates = isNineGates(context)
            if (isNineGates) add(GuobiaoFanType.NineGates)
            addAll(
                elements = honorAndTerminalPungFans(
                    context = context,
                    pungs = pungs,
                    pair = shape.pair,
                    tileSetFans = setFans,
                    isNineGates = isNineGates,
                ),
            )
            addAll(kongAndConcealedPungFans(shape.groups))
            repeat(fourOfAKindCount(tiles.filterNot { it in kongTiles })) { add(GuobiaoFanType.TileHog) }
            if (!context.isTsumo && shape.groups.size == 4 && context.hand.melds.count { it.type != MeldType.ClosedKan } == 4) {
                add(GuobiaoFanType.MeldedHand)
            }
            if (hasSingleWait) waitFan(shape.completion)?.let(::add)
        }
        return sequenceFanOptions(starts, shape.pair).flatMap { sequenceFans ->
            pungFanOptions(pungs.filterIsInstance<Tile.Numeric>()).map { pungFans -> commonFans + sequenceFans + pungFans }
        }
    }

    /**
     * 計算只看整手牌面就能判斷的番種。
     *
     * @param tiles 整手牌，包含副露與和牌張。
     * @return 成立的番種。
     */
    private fun tileSetFans(tiles: List<Tile>): List<GuobiaoFanType> = buildList {
        val numbers = tiles.filterIsInstance<Tile.Numeric>()
        val values = numbers.map { it.value }.toSet()
        val suitCount = numbers.map { it.suit }.toSet().size
        val hasHonors = numbers.size < tiles.size
        if (numbers.isEmpty()) {
            add(GuobiaoFanType.AllHonors)
        } else if (tiles.all(GuobiaoTileFaces::isTerminalOrHonor)) {
            add(if (hasHonors) GuobiaoFanType.AllTerminalsAndHonors else GuobiaoFanType.AllTerminals)
        }
        if (GuobiaoTileFaces.GREEN.containsAll(tiles)) add(GuobiaoFanType.AllGreen)
        if (GuobiaoTileFaces.REVERSIBLE.containsAll(tiles)) add(GuobiaoFanType.ReversibleTiles)
        if (suitCount == 1) add(if (hasHonors) GuobiaoFanType.HalfFlush else GuobiaoFanType.FullFlush)
        if (suitCount == 2) add(GuobiaoFanType.OneVoidedSuit)
        if (suitCount == 3 && tiles.any { it in GuobiaoTileFaces.WINDS } && tiles.any { it in GuobiaoTileFaces.DRAGONS }) {
            add(GuobiaoFanType.AllTypes)
        }
        if (!hasHonors) {
            add(GuobiaoFanType.NoHonors)
            if (values.all { it >= 7 }) add(GuobiaoFanType.UpperTiles)
            if (values.all { it in 4..6 }) add(GuobiaoFanType.MiddleTiles)
            if (values.all { it <= 3 }) add(GuobiaoFanType.LowerTiles)
            if (values.all { it > 5 }) add(GuobiaoFanType.UpperFour)
            if (values.all { it < 5 }) add(GuobiaoFanType.LowerFour)
            if (values.all { it in 2..8 }) add(GuobiaoFanType.AllSimples)
        }
    }

    /**
     * 計算需要檢查每副牌與雀頭的番種。
     *
     * @param shape 四副牌加雀頭的拆法。
     * @return 成立的番種。
     */
    private fun everyGroupFans(shape: GuobiaoWinningShape.Grouped): List<GuobiaoFanType> = buildList {
        val parts = shape.groups.map { it.group.tiles } + listOf(listOf(shape.pair))
        val isAllPungs = shape.groups.all { it.group is StandardHandGroup.Triplet }
        if (isAllPungs) {
            add(GuobiaoFanType.AllPungs)
            if (parts.flatten().all { it is Tile.Numeric && it.value % 2 == 0 }) add(GuobiaoFanType.AllEvenPungs)
        }
        if (parts.all { part -> part.any { it is Tile.Numeric && it.value == 5 } }) add(GuobiaoFanType.AllFives)
        if (parts.all { part -> part.any(GuobiaoTileFaces::isTerminalOrHonor) }) add(GuobiaoFanType.OutsideHand)
    }

    /**
     * 計算風刻、箭刻與么九刻。
     *
     * 已經用在其他番種的刻子不另計么九刻。九蓮寶燈必有一副么九刻，超過一副才另計。
     *
     * @param context 計番輸入。
     * @param pungs 刻子與槓的牌面。
     * @param pair 雀頭的牌面。
     * @param tileSetFans 整手牌面已成立的番種。
     * @param isNineGates 是否為九蓮寶燈。
     * @return 成立的番種。
     */
    private fun honorAndTerminalPungFans(
        context: GuobiaoHandValueContext,
        pungs: List<Tile>,
        pair: Tile,
        tileSetFans: List<GuobiaoFanType>,
        isNineGates: Boolean,
    ): List<GuobiaoFanType> = buildList {
        val windPungs = pungs.filter { it in GuobiaoTileFaces.WINDS }
        val roundWind = windTile(context.roundWind)
        val seatWind = windTile(context.seatWind)
        when {
            windPungs.size == 4 -> add(GuobiaoFanType.BigFourWinds)
            windPungs.size == 3 && pair in GuobiaoTileFaces.WINDS -> add(GuobiaoFanType.LittleFourWinds)
            windPungs.size == 3 -> add(GuobiaoFanType.BigThreeWinds)
        }
        if (roundWind in windPungs) add(GuobiaoFanType.PrevalentWind)
        if (seatWind in windPungs) add(GuobiaoFanType.SeatWind)

        val dragonPungCount = pungs.count { it in GuobiaoTileFaces.DRAGONS }
        when {
            dragonPungCount == 3 -> add(GuobiaoFanType.BigThreeDragons)
            dragonPungCount == 2 && pair in GuobiaoTileFaces.DRAGONS -> add(GuobiaoFanType.LittleThreeDragons)
            dragonPungCount == 2 -> add(GuobiaoFanType.TwoDragonPungs)
            dragonPungCount == 1 -> add(GuobiaoFanType.DragonPung)
        }

        if (tileSetFans.none { it in ALL_TERMINAL_OR_HONOR_FANS }) {
            val plainWindPungCount = if (windPungs.size >= 3) 0 else windPungs.count { it != roundWind && it != seatWind }
            val terminalPungCount = pungs.count(GuobiaoTileFaces::isTerminal) - (if (isNineGates) 1 else 0)
            repeat(plainWindPungCount + terminalPungCount) { add(GuobiaoFanType.PungOfTerminalsOrHonors) }
        }
    }

    /**
     * 計算槓類與暗刻類的番種，每類最多一個。
     *
     * @param groups 全部順子、刻子與槓。
     * @return 成立的番種。
     */
    private fun kongAndConcealedPungFans(groups: List<GuobiaoHandGroup>): List<GuobiaoFanType> {
        val kongs = groups.filter { it.isKong }
        val concealedKongCount = kongs.count { it.isConcealed }
        val kongFan = when (kongs.size) {
            4 -> GuobiaoFanType.FourKongs
            3 -> GuobiaoFanType.ThreeKongs
            2 -> when (concealedKongCount) {
                2 -> GuobiaoFanType.TwoConcealedKongs
                1 -> GuobiaoFanType.MeldedAndConcealedKongs
                else -> GuobiaoFanType.TwoMeldedKongs
            }
            1 -> if (concealedKongCount == 1) GuobiaoFanType.ConcealedKong else GuobiaoFanType.MeldedKong
            else -> null
        }
        val concealedPungFan = when (groups.count { it.isConcealed && it.group is StandardHandGroup.Triplet }) {
            4 -> GuobiaoFanType.FourConcealedPungs
            3 -> GuobiaoFanType.ThreeConcealedPungs
            2 -> GuobiaoFanType.TwoConcealedPungs
            else -> null
        }
        return listOfNotNull(kongFan, concealedPungFan)
    }

    /**
     * 取得和牌張完成位置對應的番種。只在聽一種牌時使用。
     *
     * @param completion 和牌張完成的位置。
     * @return 對應的番種。兩面與刻子等位置為 null。
     */
    private fun waitFan(completion: GuobiaoWinCompletion): GuobiaoFanType? = when (completion) {
        GuobiaoWinCompletion.Edge -> GuobiaoFanType.EdgeWait
        GuobiaoWinCompletion.Closed -> GuobiaoFanType.ClosedWait
        GuobiaoWinCompletion.Pair -> GuobiaoFanType.SingleWait
        GuobiaoWinCompletion.Other -> null
    }

    /**
     * 計算和牌方式與門清的番種。
     *
     * 必然門清的番種自摸時只計自摸，不計不求人。和別人打出的牌時不計門前清。
     *
     * @param context 計番輸入。
     * @param shapeFans 牌型已成立的番種。
     * @return 成立的番種。
     */
    private fun situationFans(context: GuobiaoHandValueContext, shapeFans: List<GuobiaoFanType>): List<GuobiaoFanType> = buildList {
        val situation = context.situation
        val countsConcealment = context.isMenzen && shapeFans.none { it in NECESSARILY_CONCEALED_FANS }
        if (context.isTsumo) {
            add(if (countsConcealment) GuobiaoFanType.FullyConcealedHand else GuobiaoFanType.SelfDrawn)
        } else if (countsConcealment) {
            add(GuobiaoFanType.ConcealedHand)
        }
        if (situation.isLastWallTile) add(if (context.isTsumo) GuobiaoFanType.LastTileDraw else GuobiaoFanType.LastTileClaim)
        if (situation.isReplacementWin) add(GuobiaoFanType.OutWithReplacementTile)
        if (situation.isRobbingKong) add(GuobiaoFanType.RobbingTheKong)
        if (situation.isLastOfItsKind) add(GuobiaoFanType.LastTile)
    }

    /**
     * 判斷和牌前的手牌是否為同花色的 1112345678999，並以同花色的牌和牌。
     *
     * @param context 計番輸入。
     * @return 是九蓮寶燈時為 true。
     */
    private fun isNineGates(context: GuobiaoHandValueContext): Boolean {
        val winningTile = context.winningTile as? Tile.Numeric ?: return false
        val numbers = context.hand.standingTiles.map { it.tile }.filterIsInstance<Tile.Numeric>().filter { it.suit == winningTile.suit }
        return numbers.map { it.value }.sorted() == listOf(1, 1, 1, 2, 3, 4, 5, 6, 7, 8, 9, 9, 9)
    }

    /**
     * 計算四張都在手中的牌有幾種。
     *
     * @param tiles 不含槓的牌。
     * @return 四張相同的牌面種類數。
     */
    private fun fourOfAKindCount(tiles: List<Tile>): Int = tiles.groupingBy { it }.eachCount().values.count { it == 4 }

    /**
     * 取得風向對應的風牌。
     *
     * @param wind 風向。
     * @return 風牌牌面。
     */
    private fun windTile(wind: Wind): Tile = GuobiaoTileFaces.WINDS[wind.ordinal]

    /**
     * 取得整手牌，包含副露與和牌張。
     *
     * @param context 計番輸入。
     * @return 全部牌面。
     */
    private fun allTiles(context: GuobiaoHandValueContext): List<Tile> = context.hand.allTiles.map { it.tile } + context.winningTile

    /** 預設值與番種分類。 */
    companion object {
        /** 標準規則的起和番數。 */
        const val DEFAULT_MINIMUM_FAN: Int = 8

        /** 必然門清的番種。自摸時不計不求人，和別人打出的牌時不計門前清。 */
        private val NECESSARILY_CONCEALED_FANS: Set<GuobiaoFanType> = setOf(
            GuobiaoFanType.NineGates,
            GuobiaoFanType.SevenPairs,
            GuobiaoFanType.ThirteenOrphans,
            GuobiaoFanType.FourConcealedPungs,
            GuobiaoFanType.GreaterHonorsAndKnittedTiles,
            GuobiaoFanType.LesserHonorsAndKnittedTiles,
        )

        /** 全部刻子必為一、九或字牌的番種，不另計么九刻。 */
        private val ALL_TERMINAL_OR_HONOR_FANS: Set<GuobiaoFanType> = setOf(
            GuobiaoFanType.AllHonors,
            GuobiaoFanType.AllTerminals,
            GuobiaoFanType.AllTerminalsAndHonors,
        )

        /**
         * 計法的比較順序：先比總番數，相同時選番種較高的計法。
         *
         * 結果不受輸入牌張的排列順序影響。
         */
        private val READING_ORDER: Comparator<Pair<GuobiaoWinningShape, List<GuobiaoFanType>>> =
            compareBy<Pair<GuobiaoWinningShape, List<GuobiaoFanType>>> { (_, fans) -> fans.sumOf { it.fan } }
                .thenComparator { (_, first), (_, second) ->
                    first.zip(second).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> b.compareTo(a) } ?: 0
                }
    }
}
