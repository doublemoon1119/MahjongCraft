package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandDecomposer
import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandGroup
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanResult
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.shape.HongKongHandGroup
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.shape.HongKongWinningShape
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes

/**
 * 判斷香港麻將的食糊並計番，從全部拆法中選出番數最高的結果。
 *
 * @property minimumFan 起糊番數，包含花牌的番數。範圍與 [HongKongRuleConfig.minimumWinConstraint] 相同。
 * @throws IllegalArgumentException 起糊番數超出範圍時拋出。
 */
class HongKongHandValueCalculator(
    private val minimumFan: Int = HongKongRuleConfig.STANDARD_MINIMUM_FAN,
) : HandValueCalculator<HongKongHandValueContext, HongKongHandValueResult> {
    init {
        require(minimumFan in HongKongRuleConfig.MINIMUM_FAN_RANGE) { "Minimum fan ($minimumFan) must be in ${HongKongRuleConfig.MINIMUM_FAN_RANGE}" }
    }

    override fun calculate(context: HongKongHandValueContext): HongKongHandValueResult {
        if (!hasValidTiles(context) || !hasValidSituation(context)) return INVALID
        val exposedGroups = context.hand.melds.map { groupOf(it) ?: return INVALID }
        // 番數都超過上限時選總和較大的拆法。總和也相同時，先列舉到的優先，結果不受手牌順序影響。
        return findShapes(context, exposedGroups)
            .map { shape -> resultOf(shapeFans(context, shape) + commonFans(context), shape) }
            .maxByOrNull { it.uncappedFan } ?: INVALID
    }

    /**
     * 計算以花牌食糊的番數。
     *
     * 只能另加槓上自摸、槓上槓自摸與海底撈月，不計自摸、門風花與一台花。
     *
     * 這裡只計番，不檢查當下能不能宣告。能宣告的時機只有以下兩種，由對局流程判斷：
     * - 剛補出第七或第八張花牌，還沒有放棄宣告。
     * - 閒家開局補花後已有七張花牌，輪到自己第一次摸牌之前。
     *
     * @param flowers 已亮出的全部花牌。
     * @param situation 摸到最後一張花牌時的情境。開局補到的花牌使用預設情境。
     * @return 計番結果。花牌不是七張或八張不同的牌時不能食糊。
     */
    fun calculateFlowerWin(flowers: List<Tile>, situation: HongKongWinSituation): HongKongHandValueResult {
        val flowerWin = when (flowers.size) {
            SMALL_FLOWER_WIN_SIZE -> HongKongFanType.SmallFlowerWin
            HongKongTileTypes.ALL.size -> HongKongFanType.BigFlowerWin
            else -> return INVALID
        }
        return if (hasValidFlowers(flowers)) resultOf(fans = listOf(flowerWin) + drawFans(situation), shape = null) else INVALID
    }

    /**
     * 將成立的番種整理成結果。
     *
     * @param fans 成立的番種，重複成立時重複列出。
     * @param shape 選定的拆法。以花牌食糊時為 null。
     * @return 計番結果。
     */
    private fun resultOf(fans: List<HongKongFanType>, shape: HongKongWinningShape?): HongKongHandValueResult {
        val result = HongKongHandValueResult(
            isWinningHand = false,
            fanResults = fans.sorted().groupingBy { it }.eachCount().map { (type, count) -> HongKongFanResult(type, count) },
            shape = shape,
        )
        return result.copy(isWinningHand = result.totalFan >= minimumFan)
    }

    /**
     * 列舉手牌加上食糊牌後的全部拆法。
     *
     * @param context 計番輸入。
     * @param exposedGroups 已宣告的副露。
     * @return 全部拆法。牌型不完整時為空。
     */
    private fun findShapes(context: HongKongHandValueContext, exposedGroups: List<HongKongHandGroup>): List<HongKongWinningShape> {
        val standingTiles = context.hand.standingTiles.map { it.tile }
        val grouped = StandardHandDecomposer.decompose(
            handTiles = standingTiles,
            winningTile = context.winningTile,
            exposedMeldCount = exposedGroups.size,
            targetMelds = GROUP_COUNT,
        ).map { decomposition ->
            HongKongWinningShape.Grouped(
                groups = exposedGroups + decomposition.groups.map { HongKongHandGroup(group = it, isKong = false) },
                pair = decomposition.pair,
                completesPair = decomposition.winningGroupIndex == null,
            )
        }
        val tiles = standingTiles + context.winningTile
        val isThirteenOrphans = exposedGroups.isEmpty() && tiles.size == ORPHANS.size + 1 && tiles.toSet() == ORPHANS
        return if (isThirteenOrphans) grouped + HongKongWinningShape.ThirteenOrphans else grouped
    }

    /**
     * 計算與拆法有關的番種。
     *
     * @param context 計番輸入。
     * @param shape 選定的拆法。
     * @return 成立的番種。
     */
    private fun shapeFans(context: HongKongHandValueContext, shape: HongKongWinningShape): List<HongKongFanType> = when (shape) {
        HongKongWinningShape.ThirteenOrphans -> listOf(HongKongFanType.ThirteenOrphans)
        is HongKongWinningShape.Grouped -> buildList {
            val triplets = shape.groups.map { it.group }.filterIsInstance<StandardHandGroup.Triplet>().map { it.tile }
            addAll(honorFans(context, triplets, shape.pair))
            if (triplets.isEmpty()) add(HongKongFanType.AllSequences)
            if (triplets.size == GROUP_COUNT) {
                add(HongKongFanType.AllTriplets)
                if ((triplets + shape.pair).all(ORPHANS::contains)) add(HongKongFanType.MixedTerminals)
                val hasOnlyConcealedTriplets = context.hand.melds.isEmpty() && (context.isTsumo || shape.completesPair)
                if (hasOnlyConcealedTriplets) add(HongKongFanType.FourConcealedTriplets)
            }
            if (shape.groups.all { it.isKong }) add(HongKongFanType.FourKongs)
        }
    }

    /**
     * 計算風牌與三元牌的番種。
     *
     * @param context 計番輸入。
     * @param triplets 刻子與槓的牌面。
     * @param pair 眼的牌面。
     * @return 成立的番種。
     */
    private fun honorFans(context: HongKongHandValueContext, triplets: List<Tile>, pair: Tile): List<HongKongFanType> = buildList {
        when (triplets.count(WINDS::contains)) {
            WINDS.size -> add(HongKongFanType.BigFourWinds)
            WINDS.size - 1 -> if (pair in WINDS) add(HongKongFanType.SmallFourWinds)
        }
        val dragonCount = triplets.count(DRAGONS::contains)
        when (dragonCount) {
            DRAGONS.size -> add(HongKongFanType.BigThreeDragons)
            DRAGONS.size - 1 -> if (pair in DRAGONS) add(HongKongFanType.SmallThreeDragons)
        }
        repeat(dragonCount) { add(HongKongFanType.DragonTriplet) }
        if (windTile(context.roundWind) in triplets) add(HongKongFanType.PrevailingWind)
        if (windTile(context.seatWind) in triplets) add(HongKongFanType.SeatWind)
    }

    /**
     * 計算與拆法無關的番種：牌的組成、食糊情境與花牌。
     *
     * @param context 計番輸入。
     * @return 成立的番種。
     */
    private fun commonFans(context: HongKongHandValueContext): List<HongKongFanType> = buildList {
        addAll(compositionFans(allTiles(context)))
        if (isNineGates(context)) add(HongKongFanType.NineGates)
        if (context.situation.isOpeningWin) add(if (context.isTsumo) HongKongFanType.HeavenlyHand else HongKongFanType.EarthlyHand)
        if (context.isTsumo) add(HongKongFanType.SelfDraw)
        if (context.situation.isRobbingKong) add(HongKongFanType.RobbingKong)
        addAll(drawFans(context.situation))
        if (context.useFlowerTiles) {
            addAll(flowerFans(context.flowers, context.seatWind))
        } else if (context.isMenzen) {
            add(HongKongFanType.ConcealedHand)
        }
    }

    /**
     * 計算整副牌的花色組成。
     *
     * @param tiles 包含副露與食糊牌的全部牌面。
     * @return 成立的番種。
     */
    private fun compositionFans(tiles: List<Tile>): List<HongKongFanType> = buildList {
        val numbers = tiles.filterIsInstance<Tile.Numeric>()
        val hasHonors = numbers.size < tiles.size
        val suitCount = numbers.map { it.suit }.toSet().size
        if (suitCount == 0) add(HongKongFanType.AllHonors)
        if (suitCount == 1) add(if (hasHonors) HongKongFanType.HalfFlush else HongKongFanType.FullFlush)
        if (!hasHonors && numbers.all(ORPHANS::contains)) add(HongKongFanType.AllTerminals)
    }

    /**
     * 判斷九子連環。
     *
     * @param context 計番輸入。
     * @return 自摸時湊齊牌型，或食別人的牌前已湊齊 1112345678999 時為 true。
     */
    private fun isNineGates(context: HongKongHandValueContext): Boolean {
        if (context.hand.melds.isNotEmpty()) return false
        val standingTiles = context.hand.standingTiles.map { it.tile }
        val suit = (context.winningTile as? Tile.Numeric)?.suit ?: return false
        val base = NINE_GATES_VALUES.map { Tile.Numeric(suit, it) }
        val rest = (if (context.isTsumo) standingTiles + context.winningTile else standingTiles).toMutableList()
        return base.all(rest::remove) && rest.all { it is Tile.Numeric && it.suit == suit }
    }

    /**
     * 計算自摸時依摸牌方式成立的番種。以花牌食糊時也適用。
     *
     * @param situation 食糊情境。
     * @return 成立的番種。
     */
    private fun drawFans(situation: HongKongWinSituation): List<HongKongFanType> = buildList {
        if (situation.isLastWallTile) add(HongKongFanType.LastWallTile)
        if (situation.consecutiveKongs >= 1) add(HongKongFanType.KongReplacement)
        if (situation.consecutiveKongs >= 2) add(HongKongFanType.ConsecutiveKongWin)
    }

    /**
     * 計算花牌的番種。
     *
     * @param flowers 已補出的花牌。
     * @param seatWind 食糊者的門風。
     * @return 成立的番種。
     */
    private fun flowerFans(flowers: List<Tile>, seatWind: Wind): List<HongKongFanType> = buildList {
        if (flowers.isEmpty()) add(HongKongFanType.NoFlowers)
        repeat(flowers.count { HongKongTileTypes.isSeatFlower(it, seatWind) }) { add(HongKongFanType.SeatFlower) }
        val typeIds = flowers.filterIsInstance<Tile.Extension>().map { it.typeId }
        listOf(HongKongTileTypes.SEASONS, HongKongTileTypes.PLANTS).filter(typeIds::containsAll).forEach { _ -> add(HongKongFanType.FlowerSet) }
    }

    /**
     * 檢查牌種、每種牌的張數與花牌是否合理。
     *
     * @param context 計番輸入。
     * @return 牌面資料可用於計番時為 true。
     */
    private fun hasValidTiles(context: HongKongHandValueContext): Boolean {
        val tiles = allTiles(context)
        return tiles.none { it is Tile.Extension } &&
            tiles.groupingBy { it }.eachCount().values.all { it <= COPIES_PER_TILE } &&
            hasValidFlowers(context.flowers) &&
            (context.useFlowerTiles || context.flowers.isEmpty())
    }

    /**
     * 檢查花牌是否都是不同的香港麻將花牌。
     *
     * @param flowers 要檢查的花牌。
     * @return 沒有其他牌也沒有重複時為 true。
     */
    private fun hasValidFlowers(flowers: List<Tile>): Boolean = flowers.all(HongKongTileTypes::isFlower) && flowers.toSet().size == flowers.size

    /**
     * 檢查食糊情境之間有沒有矛盾。
     *
     * @param context 計番輸入。
     * @return 情境可能同時成立時為 true。
     */
    private fun hasValidSituation(context: HongKongHandValueContext): Boolean {
        val situation = context.situation
        val kongCount = context.hand.melds.count { it.isKong }
        return when {
            !context.isTsumo && (situation.isLastWallTile || situation.consecutiveKongs > 0) -> false
            situation.consecutiveKongs > kongCount -> false
            situation.isRobbingKong && (context.isTsumo || situation.isOpeningWin) -> false
            // 開槓的玩家已有另外三張，食糊的玩家不會再有同一種牌。
            situation.isRobbingKong && context.hand.allTiles.any { it.tile == context.winningTile } -> false
            situation.isOpeningWin && context.hand.melds.isNotEmpty() -> false
            situation.isOpeningWin && context.isTsumo != (context.seatWind == Wind.EAST) -> false
            else -> true
        }
    }

    /**
     * 將副露轉為一副牌。
     *
     * @param meld 已宣告的副露。
     * @return 對應的一副牌。副露內容與種類不符，或不是香港麻將的副露種類時為 null。
     */
    private fun groupOf(meld: Meld): HongKongHandGroup? {
        val tiles = meld.tiles.map { it.tile }
        val first = tiles.minByOrNull { (it as? Tile.Numeric)?.value ?: 0 } ?: return null
        if (meld.type == MeldType.Chi) {
            val sequence = (first as? Tile.Numeric)?.takeIf { it.value <= LAST_SEQUENCE_START }?.let(StandardHandGroup::Sequence)
            return sequence?.takeIf { tiles.size == it.tiles.size && tiles.containsAll(it.tiles) }?.let { HongKongHandGroup(group = it, isKong = false) }
        }
        val expectedSize = when {
            meld.isKong -> COPIES_PER_TILE
            meld.type == MeldType.Pon -> COPIES_PER_TILE - 1
            else -> return null
        }
        return if (tiles.size == expectedSize && tiles.all { it == first }) HongKongHandGroup(StandardHandGroup.Triplet(first), meld.isKong) else null
    }

    /**
     * 取得手牌、副露與食糊牌的全部牌面，槓以四張計。
     *
     * @param context 計番輸入。
     * @return 全部牌面。
     */
    private fun allTiles(context: HongKongHandValueContext): List<Tile> = context.hand.allTiles.map { it.tile } + context.winningTile

    /**
     * 取得風對應的字牌。
     *
     * @param wind 圈風或門風。
     * @return 風牌。
     */
    private fun windTile(wind: Wind): Tile = WINDS[wind.ordinal]

    /** 是否為槓。 */
    private val Meld.isKong: Boolean get() = type == MeldType.OpenKan || type == MeldType.AddedKan || type == MeldType.ClosedKan

    private companion object {
        /** 不能食糊的結果。 */
        val INVALID: HongKongHandValueResult = HongKongHandValueResult(isWinningHand = false, fanResults = emptyList(), shape = null)

        /** 一副牌的組合數，不含眼。 */
        const val GROUP_COUNT: Int = 4

        /** 每種牌的張數。 */
        const val COPIES_PER_TILE: Int = 4

        /** 順子第一張的最大點數。 */
        const val LAST_SEQUENCE_START: Int = 7

        /** 小花糊的花牌張數。 */
        const val SMALL_FLOWER_WIN_SIZE: Int = 7

        /** 九子連環固定的十三張牌點數。 */
        val NINE_GATES_VALUES: List<Int> = listOf(1, 1, 1, 2, 3, 4, 5, 6, 7, 8, 9, 9, 9)

        /** 依東、南、西、北排列的風牌。 */
        val WINDS: List<Tile> = listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.North)

        /** 中、發、白。 */
        val DRAGONS: List<Tile> = listOf(Tile.Honor.Red, Tile.Honor.Green, Tile.Honor.White)

        /** 十三種一、九與字牌。 */
        val ORPHANS: Set<Tile> = Tile.Suit.entries.flatMap { listOf(Tile.Numeric(it, 1), Tile.Numeric(it, 9)) }.toSet() + WINDS + DRAGONS
    }
}
