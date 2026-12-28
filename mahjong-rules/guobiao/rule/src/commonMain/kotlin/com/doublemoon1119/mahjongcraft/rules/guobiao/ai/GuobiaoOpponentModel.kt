package com.doublemoon1119.mahjongcraft.rules.guobiao.ai

import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.WaitShapeDanger
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ReadingDepth
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ThreatEstimate
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoScoreConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoPaymentCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileFaces
import kotlin.uuid.Uuid

/**
 * 國標麻將的對手模型，只使用公開資訊。
 *
 * - 捨牌危險度：依聽牌型估計（[WaitShapeDanger]）。國標麻將沒有振聽，對手自己打過的牌仍可能讓他和牌，因此不排除任何牌。
 *   對手的副露看得出正在做清一色或混一色時，其他花色較安全。進階深度在捨牌夠多後由共用的讀牌判斷，不重複計算。
 * - 對手威脅：依副露數與捨牌數估計聽牌可能性。
 * - 打點：以起和番數加上看得到的花牌與刻子估計，並依副露看出的牌型提高。
 *
 * 所有規則共用的讀牌由 AI 的讀牌登記在進階深度時另外套用，不在這裡處理。
 *
 * @property config 規則設定。
 * @property readingDepth 推測對手手牌的深度。
 */
class GuobiaoOpponentModel(
    private val config: GuobiaoRuleConfig,
    override val readingDepth: ReadingDepth,
) : OpponentModel {
    private val waitShapeDanger = WaitShapeDanger(tileKinds = GuobiaoTileFaces.ALL, copiesPerTile = COPIES_PER_TILE)

    override fun baselineWinValue(view: PositionView, playerId: Uuid): Int {
        val fan = estimatedFan(view.player(playerId))
        // 評估者放槍時只付自己的部分，另外兩家各付底分。
        return if (playerId == view.evaluatorId) GuobiaoPaymentCalculator.discardWinTotal(fan) else GuobiaoScoreConfig.BASE_SCORE + fan
    }

    override fun discardDanger(
        view: PositionView,
        opponentId: Uuid,
        tile: Tile,
    ): Double {
        val danger = waitShapeDanger.estimate(view, tile, unwinnableTiles = emptySet())
        val opponent = view.player(opponentId)
        // 進階深度在捨牌夠多後由共用的讀牌判斷染手。
        if (readingDepth == ReadingDepth.ADVANCED && opponent.discardPile.entries.size >= SHARED_FLUSH_READING_DISCARDS) return danger
        val suit = visibleSuit(opponent) ?: return danger
        val fits = tile is Tile.Honor || tile is Tile.Numeric && tile.suit == suit
        return if (fits) (danger * FLUSH_TILE_FACTOR).coerceAtMost(1.0) else danger * OTHER_SUIT_FACTOR
    }

    override fun threat(view: PositionView, opponentId: Uuid): ThreatEstimate {
        val opponent = view.player(opponentId)
        val openMelds = opponent.hand.melds.count { it.type != MeldType.ClosedKan }
        val profile = READINESS_BY_OPEN_MELDS[openMelds.coerceAtMost(READINESS_BY_OPEN_MELDS.lastIndex)]
        return ThreatEstimate(
            readyProbability = (profile.base + profile.perDiscard * opponent.discardPile.entries.size).coerceAtMost(profile.cap),
            expectedWinValue = baselineWinValue(view, opponentId),
        )
    }

    /**
     * 估計 [player] 一手和牌的總番數，包含花牌。
     *
     * @param player 要估計的玩家。
     * @return 估計番數。
     */
    private fun estimatedFan(player: MahjongPlayerSnapshot): Int {
        val triplets = player.hand.melds.filter { it.type != MeldType.Chi }.mapNotNull { meld -> meld.tiles.firstNotNullOfOrNull { it.tile } }
        val dragonFan = triplets.count { it in GuobiaoTileFaces.DRAGONS } * GuobiaoFanType.DragonPung.fan
        val flushFan = if (visibleSuit(player) == null) 0 else GuobiaoFanType.HalfFlush.fan
        return config.minimumWinConstraint + EXTRA_FAN + dragonFan + flushFan + player.flowers().size
    }

    /**
     * 取得 [player] 的副露看得出正在收集的花色。
     *
     * @param player 要檢查的玩家。
     * @return 兩副以上明的副露都是同一種花色或字牌時的花色。看不出來時為 null。
     */
    private fun visibleSuit(player: MahjongPlayerSnapshot): Tile.Suit? {
        val melds = player.hand.melds.mapNotNull { meld -> meld.tiles.firstNotNullOfOrNull { it.tile } }
        return if (melds.size < FLUSH_MELD_COUNT) null else melds.filterIsInstance<Tile.Numeric>().map { it.suit }.distinct().singleOrNull()
    }

    /** 取得玩家已補出的花牌。 */
    private fun MahjongPlayerSnapshot.flowers(): List<Tile> = tileAreas.firstOrNull { it.id == GuobiaoPlayerTileAreaIds.FLOWERS }?.tiles.orEmpty().mapNotNull { it.tile }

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

    /** [GuobiaoOpponentModel] 的估計參數。 */
    private companion object {
        /** 每種牌的張數。 */
        const val COPIES_PER_TILE = 4

        /** 和牌時平均超過起和番數的番數。 */
        const val EXTRA_FAN = 4

        /** 共用的讀牌開始依牌河判斷染手所需的捨牌數。捨牌更少時由這個模型只依副露判斷。 */
        const val SHARED_FLUSH_READING_DISCARDS = 5

        /** 看得出收集同一種花色所需的副露數。 */
        const val FLUSH_MELD_COUNT = 2

        /** 對手收集的花色與字牌的危險倍率。 */
        const val FLUSH_TILE_FACTOR = 1.5

        /** 對手收集的花色以外的危險倍率。 */
        const val OTHER_SUIT_FACTOR = 0.4

        /** 依公開副露數（0、1、2、3、4 組以上）估計聽牌可能性的參數。要湊足番數，因此比一般規則慢聽牌。 */
        val READINESS_BY_OPEN_MELDS: List<ReadinessProfile> = listOf(
            ReadinessProfile(base = 0.0, perDiscard = 0.015, cap = 0.35),
            ReadinessProfile(base = 0.03, perDiscard = 0.02, cap = 0.45),
            ReadinessProfile(base = 0.1, perDiscard = 0.025, cap = 0.6),
            ReadinessProfile(base = 0.3, perDiscard = 0.03, cap = 0.8),
            ReadinessProfile(base = 0.6, perDiscard = 0.03, cap = 0.9),
        )
    }
}
