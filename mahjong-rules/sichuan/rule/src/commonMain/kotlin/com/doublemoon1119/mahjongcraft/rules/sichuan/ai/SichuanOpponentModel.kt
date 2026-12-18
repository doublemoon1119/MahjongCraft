package com.doublemoon1119.mahjongcraft.rules.sichuan.ai

import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.WaitShapeDanger
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ReadingDepth
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ThreatEstimate
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponentViews
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanPaymentCalculator
import kotlin.uuid.Uuid

/**
 * 四川麻將的對手模型，只使用公開資訊。
 *
 * - 已經和牌、離開這一局的玩家（例如血戰到底）不會再和牌：不構成威脅，打什麼都安全。
 * - 捨牌危險度：對手定缺的那一門公開，而且對手不能和定缺的牌，因此那一門對這位對手完全安全。
 *   其餘的牌依聽牌型估計（[WaitShapeDanger]），四川麻將沒有振聽，對手自己打過的牌不排除。
 * - 對手威脅：依副露數與捨牌數估計聽牌可能性。
 * - 打點：從看得到的副露估計番數（例如全是碰或槓時可能是對對胡，同一門時可能是清一色，每個槓算一根），
 *   依封頂截斷後以一家放槍的付款換成分數。
 *
 * @property scoreConfig 本局的底分、封頂與自摸加分。
 * @property readingDepth 推測對手手牌的深度。
 */
class SichuanOpponentModel(
    private val scoreConfig: SichuanScoreConfig,
    override val readingDepth: ReadingDepth,
) : OpponentModel {
    private val waitShapeDanger = WaitShapeDanger(tileKinds = TILE_KINDS, copiesPerTile = COPIES_PER_TILE)

    /** 一家放槍時 [playerId] 的收入。評估者本人和對手都用同一種估計。 */
    override fun baselineWinValue(view: PositionView, playerId: Uuid): Int = SichuanPaymentCalculator.calculate(
        config = scoreConfig,
        payerIds = listOf(view.evaluatorId),
        totalFan = estimatedFan(view.player(playerId)),
        isTsumo = false,
    ).totalGained

    override fun discardDanger(
        view: PositionView,
        opponentId: Uuid,
        tile: Tile,
    ): Double {
        if (opponentId in view.snapshot.finishedPlayerIds) return 0.0
        val voidSuit = view.player(opponentId).componentViews[SichuanPlayerComponentViews.VOID_SUIT] ?: return waitShapeDanger.estimate(view, tile, emptySet())
        if ((tile as? Tile.Numeric)?.suit == voidSuit) return 0.0
        return waitShapeDanger.estimate(view, tile, unwinnableTiles = (1..9).mapTo(mutableSetOf()) { Tile.Numeric(voidSuit, it) })
    }

    override fun threat(view: PositionView, opponentId: Uuid): ThreatEstimate {
        if (opponentId in view.snapshot.finishedPlayerIds) return ThreatEstimate(readyProbability = 0.0, expectedWinValue = 0)
        val opponent = view.player(opponentId)
        val openMelds = opponent.hand.melds.count { it.type != MeldType.ClosedKan }
        val readyProbability = BASE_READY_PROBABILITY +
            READY_PROBABILITY_PER_DISCARD * opponent.discardPile.entries.size +
            READY_PROBABILITY_PER_MELD * openMelds
        return ThreatEstimate(
            readyProbability = readyProbability.coerceAtMost(MAX_READY_PROBABILITY),
            expectedWinValue = baselineWinValue(view, opponentId),
        )
    }

    /**
     * 從看得到的副露估計 [player] 一手和牌的番數，已依封頂截斷。
     *
     * @param player 要估計的玩家。
     * @return 估計番數。
     */
    private fun estimatedFan(player: MahjongPlayerSnapshot): Int {
        val melds = player.hand.melds
        val shaped = melds.size >= PATTERN_MELDS
        val allPungs = shaped && melds.all { it.type != MeldType.Chi }
        val suits = melds.flatMap { meld -> meld.tiles.mapNotNull { (it.tile as? Tile.Numeric)?.suit } }.toSet()
        val oneSuit = shaped && suits.size == 1
        val roots = melds.count { it.type == MeldType.OpenKan || it.type == MeldType.ClosedKan || it.type == MeldType.AddedKan }
        val fan = BASELINE_FAN + (if (allPungs) ALL_PUNGS_FAN else 0) + (if (oneSuit) FULL_FLUSH_FAN else 0) + roots
        return fan.coerceAtMost(scoreConfig.fanCap)
    }

    /** [SichuanOpponentModel] 的估計參數。 */
    private companion object {
        /** 每種牌的張數。 */
        const val COPIES_PER_TILE = 4

        /** 看不出牌型時估計的番數，涵蓋常見的自摸、根與槓上開花。 */
        const val BASELINE_FAN = 1

        /** 至少有幾組副露才從副露推測牌型。 */
        const val PATTERN_MELDS = 2

        /** 對對胡的番數。 */
        const val ALL_PUNGS_FAN = 1

        /** 清一色的番數。 */
        const val FULL_FLUSH_FAN = 2

        /** 沒有副露也沒有捨牌時的聽牌可能性。 */
        const val BASE_READY_PROBABILITY = 0.03

        /** 每一張捨牌增加的聽牌可能性。 */
        const val READY_PROBABILITY_PER_DISCARD = 0.03

        /** 每一組副露增加的聽牌可能性。 */
        const val READY_PROBABILITY_PER_MELD = 0.12

        /** 聽牌可能性的上限。 */
        const val MAX_READY_PROBABILITY = 0.9

        /** 四川麻將的 27 種數牌。 */
        val TILE_KINDS: List<Tile> = Tile.Suit.entries.flatMap { suit -> (1..9).map { Tile.Numeric(suit, it) } }
    }
}
