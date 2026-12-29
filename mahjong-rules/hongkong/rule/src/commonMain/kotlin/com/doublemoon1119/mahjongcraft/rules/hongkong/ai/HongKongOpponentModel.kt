package com.doublemoon1119.mahjongcraft.rules.hongkong.ai

import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.WaitShapeDanger
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ReadingDepth
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ThreatEstimate
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongPaymentCalculator
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileFaces
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import kotlin.uuid.Uuid

/**
 * 香港麻將的對手模型，只使用公開資訊。
 *
 * - 捨牌危險度：依聽牌型估計（[WaitShapeDanger]）。對手自己打過的牌仍可能讓他食糊，因此不排除任何牌。
 *   對手的副露看得出收集同一種花色時，其他花色較安全。進階深度在捨牌夠多後由共用的讀牌判斷，不重複計算。
 * - 包牌：會讓自己包牌的牌提高危險度，因為之後對手自摸時要付三家的分數。
 * - 對手威脅：依副露數與捨牌數估計聽牌可能性。
 * - 打點：以看得到的花牌與副露估計番數，至少是起糊番數，再換成出銃者要付的分數。
 *
 * 所有規則共用的讀牌由 AI 的讀牌登記在進階深度時另外套用，不在這裡處理。
 *
 * @property config 規則設定。
 * @property readingDepth 推測對手手牌的深度。
 */
class HongKongOpponentModel(
    private val config: HongKongRuleConfig,
    override val readingDepth: ReadingDepth,
) : OpponentModel {
    private val waitShapeDanger = WaitShapeDanger(tileKinds = HongKongTileFaces.ALL, copiesPerTile = COPIES_PER_TILE)

    private val ownHandValue = HongKongOwnHandValue(config.minimumWinConstraint, config.scoreConfig.pointScale)

    /** 依計分設定計算付分。 */
    private val payments = HongKongPaymentCalculator(config.scoreConfig)

    /** 評估者本人依手牌離起糊番數多遠估計，其他玩家只看公開資訊。 */
    override fun baselineWinValue(view: PositionView, playerId: Uuid): Int {
        val player = view.player(playerId)
        if (playerId != view.evaluatorId) return payments.discarderPayment(estimatedFan(view, player))
        val concealedFan = if (!config.useFlowerTiles && player.hand.melds.isEmpty()) HongKongFanType.ConcealedHand.fan else 0
        return ownHandValue.estimate(player, flowerFan(player) + concealedFan) { honorFan(view, player, it) }
    }

    override fun discardDanger(
        view: PositionView,
        opponentId: Uuid,
        tile: Tile,
    ): Double {
        val opponent = view.player(opponentId)
        val danger = waitShapeDanger.estimate(view, tile, unwinnableTiles = emptySet())
        // 進階深度在捨牌夠多後由共用的讀牌判斷染手。
        val sharedReadingJudgesFlush = readingDepth == ReadingDepth.ADVANCED && opponent.discardPile.entries.size >= SHARED_FLUSH_READING_DISCARDS
        val suit = if (sharedReadingJudgesFlush) null else visibleSuit(opponent)
        val suitFactor = when {
            suit == null -> 1.0
            tile is Tile.Honor || tile is Tile.Numeric && tile.suit == suit -> FLUSH_TILE_FACTOR
            else -> OTHER_SUIT_FACTOR
        }
        val liabilityFactor = if (causesLiability(view, opponent, tile)) LIABILITY_FACTOR else 1.0
        return (danger * suitFactor * liabilityFactor).coerceAtMost(1.0)
    }

    override fun threat(view: PositionView, opponentId: Uuid): ThreatEstimate = ThreatEstimate(
        readyProbability = readyProbability(view.player(opponentId)),
        expectedWinValue = baselineWinValue(view, opponentId),
    )

    /**
     * 依公開副露數與捨牌數估計 [player] 聽牌的可能性。
     *
     * @param player 要估計的玩家。
     * @return 0 到 1 的可能性。
     */
    private fun readyProbability(player: MahjongPlayerSnapshot): Double {
        val openMelds = player.hand.melds.count { it.type != MeldType.ClosedKan }
        val profile = READINESS_BY_OPEN_MELDS[openMelds.coerceAtMost(READINESS_BY_OPEN_MELDS.lastIndex)]
        return (profile.base + profile.perDiscard * player.discardPile.entries.size).coerceAtMost(profile.cap)
    }

    /**
     * 判斷 [opponent] 取走 [tile] 後，打牌者是否要包牌。
     *
     * 對手已經有四組副露，或湊不出需要的另外兩張牌時，不可能再碰或上這張牌，也就沒有包牌的危險。
     *
     * @param view 局面視角。
     * @param opponent 可能取走這張牌的對手。
     * @param tile 考慮打出的牌。
     * @return 對手已有三副副露，或這是他缺的第三種三元牌，而且他還可能取走這張牌時為 true。
     */
    private fun causesLiability(view: PositionView, opponent: MahjongPlayerSnapshot, tile: Tile): Boolean {
        if (!config.liability || opponent.hand.melds.size > LIABLE_MELD_COUNT) return false
        val canFormTriplet = unseenCopies(view, tile) >= CLAIM_TILE_COUNT
        val dragonSets = opponent.tripletFaces().filter { it in HongKongTileFaces.DRAGONS }
        val completesDragons = tile in HongKongTileFaces.DRAGONS && tile !in dragonSets && dragonSets.size == HongKongTileFaces.DRAGONS.size - 1
        val completesMelds = opponent.hand.melds.size == LIABLE_MELD_COUNT
        return canFormTriplet && (completesDragons || completesMelds) || completesMelds && canFormSequence(view, opponent, tile)
    }

    /**
     * 判斷 [opponent] 是否還可能上 [tile]。只有下家可以上牌。
     *
     * @param view 局面視角。
     * @param opponent 可能上牌的對手。
     * @param tile 考慮打出的牌。
     * @return 對手是下家，而且某一組順子缺的兩張牌都還有沒看到的時為 true。
     */
    private fun canFormSequence(view: PositionView, opponent: MahjongPlayerSnapshot, tile: Tile): Boolean {
        val players = view.snapshot.players
        val isNextPlayer = players.indexOf(opponent) == (players.indexOf(view.evaluator) + 1) % players.size
        if (tile !is Tile.Numeric || !isNextPlayer) return false
        return SEQUENCE_NEIGHBOR_OFFSETS.any { offsets ->
            offsets.map { tile.value + it }.all { it in NUMERIC_VALUES && unseenCopies(view, Tile.Numeric(tile.suit, it)) > 0 }
        }
    }

    /**
     * 計算評估者還沒看到的 [tile] 張數。
     *
     * @param view 局面視角。
     * @param tile 要計算的牌面。
     * @return 總張數扣除自己的手牌、牌河與所有副露後的張數。
     */
    private fun unseenCopies(view: PositionView, tile: Tile): Int {
        val ownTiles = view.evaluator.hand.standingTiles.distinctBy { it.id }
        val publicTiles = view.snapshot.players.flatMap { player ->
            player.discardPile.entries.filterNot { it.isTaken }.map { it.tile } + player.hand.melds.flatMap { it.tiles }
        }
        return COPIES_PER_TILE - (ownTiles + publicTiles).count { it.tile == tile }
    }

    /**
     * 估計 [player] 一手食糊的番數。
     *
     * @param view 局面視角。
     * @param player 要估計的玩家。
     * @return 估計番數，介於起糊番數與上限之間。
     */
    private fun estimatedFan(view: PositionView, player: MahjongPlayerSnapshot): Int {
        val triplets = player.tripletFaces()
        val honorFan = triplets.sumOf { honorFan(view, player, it) }
        val flushFan = if (visibleSuit(player) == null) 0 else HongKongFanType.HalfFlush.fan
        val tripletFan = if (triplets.size >= PATTERN_MELD_COUNT && triplets.size == player.hand.melds.size) HongKongFanType.AllTriplets.fan else 0
        return (BASE_FAN + honorFan + flushFan + tripletFan + flowerFan(player)).coerceIn(config.minimumWinConstraint, HongKongFanType.MAX_FAN)
    }

    /**
     * 計算 [face] 組成刻子或槓時的番數。
     *
     * @param view 局面視角。
     * @param player 持有刻子的玩家。
     * @param face 刻子的牌面。
     * @return 三元牌、圈風與門風的番數。
     */
    private fun honorFan(view: PositionView, player: MahjongPlayerSnapshot, face: Tile): Int = listOf(face in HongKongTileFaces.DRAGONS, face == windTile(view.snapshot.prevalentWind), face == windTile(player.seatWind)).count { it }

    /**
     * 計算 [player] 亮出的花牌的番數。
     *
     * @param player 要計算的玩家。
     * @return 門風花與一台花的番數。沒有花牌時計無花。
     */
    private fun flowerFan(player: MahjongPlayerSnapshot): Int {
        if (!config.useFlowerTiles) return 0
        val flowers = player.tileAreas.firstOrNull { it.id == HongKongPlayerTileAreaIds.FLOWERS }?.tiles.orEmpty().mapNotNull { it.tile }
        if (flowers.isEmpty()) return HongKongFanType.NoFlowers.fan
        val revealed = flowers.filterIsInstance<Tile.Extension>().map { it.typeId }
        val sets = listOf(HongKongTileTypes.SEASONS, HongKongTileTypes.PLANTS).count(revealed::containsAll)
        return flowers.count { HongKongTileTypes.isSeatFlower(it, player.seatWind) } * HongKongFanType.SeatFlower.fan + sets * HongKongFanType.FlowerSet.fan
    }

    /**
     * 取得 [player] 的副露看得出正在收集的花色。
     *
     * @param player 要檢查的玩家。
     * @return 兩副以上的副露都是同一種花色或字牌時的花色。看不出來時為 null。
     */
    private fun visibleSuit(player: MahjongPlayerSnapshot): Tile.Suit? {
        val faces = player.hand.melds.mapNotNull { meld -> meld.tiles.firstNotNullOfOrNull { it.tile } }
        return if (faces.size < PATTERN_MELD_COUNT) null else faces.filterIsInstance<Tile.Numeric>().map { it.suit }.distinct().singleOrNull()
    }

    /** 取得副露中每副刻子與槓的牌面。 */
    private fun MahjongPlayerSnapshot.tripletFaces(): List<Tile> = hand.melds.filter { it.type != MeldType.Chi }.mapNotNull { meld -> meld.tiles.firstNotNullOfOrNull { it.tile } }

    /** 取得 [wind] 對應的風牌。 */
    private fun windTile(wind: Wind): Tile = HongKongTileFaces.WINDS[wind.ordinal]

    /**
     * 依副露數估計聽牌可能性的參數。
     *
     * @property base 沒有捨牌時的聽牌可能性。
     * @property perDiscard 每一張捨牌增加的聽牌可能性。
     * @property cap 聽牌可能性的上限。
     */
    private data class ReadinessProfile(
        val base: Double,
        val perDiscard: Double,
        val cap: Double,
    )

    /** [HongKongOpponentModel] 的估計參數。 */
    private companion object {
        /** 每種牌的張數。 */
        const val COPIES_PER_TILE = 4

        /** 看不出牌型時的番數。 */
        const val BASE_FAN = 1

        /** 共用的讀牌開始依牌河判斷染手所需的捨牌數。捨牌更少時由這個模型只依副露判斷。 */
        const val SHARED_FLUSH_READING_DISCARDS = 5

        /** 看得出花色或對對糊所需的副露數。 */
        const val PATTERN_MELD_COUNT = 2

        /** 再取走一張別人的牌就造成十二章包的副露數。 */
        const val LIABLE_MELD_COUNT = 3

        /** 取走別人的牌來碰時，手上需要的同種牌張數。 */
        const val CLAIM_TILE_COUNT = 2

        /** 數牌的點數範圍。 */
        val NUMERIC_VALUES = 1..9

        /** 上牌時手上兩張牌與取走的牌的點數差。 */
        val SEQUENCE_NEIGHBOR_OFFSETS = listOf(listOf(-2, -1), listOf(-1, 1), listOf(1, 2))

        /** 對手收集的花色與字牌的危險倍率。 */
        const val FLUSH_TILE_FACTOR = 1.5

        /** 對手收集的花色以外的危險倍率。 */
        const val OTHER_SUIT_FACTOR = 0.4

        /** 會讓自己包牌的牌的危險倍率。 */
        const val LIABILITY_FACTOR = 2.5

        /** 依公開副露數（0、1、2、3、4 組以上）估計聽牌可能性的參數。 */
        val READINESS_BY_OPEN_MELDS: List<ReadinessProfile> = listOf(
            ReadinessProfile(base = 0.0, perDiscard = 0.02, cap = 0.4),
            ReadinessProfile(base = 0.05, perDiscard = 0.025, cap = 0.5),
            ReadinessProfile(base = 0.15, perDiscard = 0.03, cap = 0.7),
            ReadinessProfile(base = 0.35, perDiscard = 0.03, cap = 0.85),
            ReadinessProfile(base = 0.7, perDiscard = 0.03, cap = 0.95),
        )
    }
}
