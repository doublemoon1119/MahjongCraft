package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import kotlin.uuid.Uuid

/**
 * 本局結束時一併列出本局多筆結算的呈現：每筆胡牌的贏家詳情照順序列出，分數排行只在最後列一次整局合計。
 *
 * - 合計排行：結算前的分數與名次取本局第一筆列出的結算之前，結算後取本局結束時。
 * - 收付條列取結束本局時算出的整局合計（[RoundTotal]），與牌譜回放相同：依先後列出每筆結算與即時收付，
 *   收付說明不完整的玩家只列分數變化。
 * - 較早的胡牌只列贏家詳情；沒有贏家詳情可列的較早胡牌不再單獨顯示，分數照樣算進合計。
 * - 有列出詳情的贏家依序接續編號，面板標題可以標出目前是第幾位、共幾位。
 */
object RoundEndScoreTotal {
    /**
     * 本局以胡牌結束時的結算。
     *
     * @param earlier 本局較早的胡牌結算，依胡牌先後排列。
     * @param final 結束本局的胡牌結算。
     * @param total 結束本局時算出的整局合計。沒有時不列收付，只列分數變化。
     * @return 依序呈現的較早胡牌，以及排行改成整局合計的最後一筆。沒有較早的胡牌時原樣回傳。
     */
    fun ofWins(
        earlier: List<WinSettlementPresentationRequest>,
        final: WinSettlementPresentationRequest,
        total: RoundTotal?,
    ): Pair<List<WinSettlementPresentationRequest>, WinSettlementPresentationRequest> {
        if (earlier.isEmpty()) return earlier to final
        val combined = final.copy(
            ranking = ScoreRankingPresentation(final.ranking.players.map { it.fromRoundStart(earlier.first().ranking.players) }),
            paymentReasonsByPlayerId = total.linesByPlayerId(),
        )
        if (!combined.includesWinnerDetails) return numbered(detailsOnly(earlier)) to combined
        val numbered = numbered(detailsOnly(earlier) + combined)
        return numbered.dropLast(1) to numbered.last()
    }

    /**
     * 本局以胡牌以外的方式結束、之前有人胡牌時的結算，例如流局或強制結束。
     *
     * @param request 結束本局的結算。
     * @param total 結束本局時算出的整局合計。沒有時不列收付，只列分數變化。
     * @return 較早的胡牌只列贏家詳情、排行改成整局合計的結算。沒有較早的胡牌時原樣回傳。
     */
    fun ofDraw(request: ExhaustiveDrawSettlementPresentationRequest, total: RoundTotal?): ExhaustiveDrawSettlementPresentationRequest {
        val earlier = request.earlierWinSettlements
        if (earlier.isEmpty()) return request
        val lines = total.linesByPlayerId()
        return request.copy(
            players = request.players.map { player ->
                player.copy(
                    ranking = player.ranking.fromRoundStart(earlier.first().ranking.players),
                    paymentReasons = lines[player.ranking.playerId].orEmpty(),
                )
            },
            earlierWinSettlements = numbered(detailsOnly(earlier)),
        )
    }

    /**
     * 合計中列出收付的玩家與他們的收付。
     *
     * @return 依玩家的收付。只列分數變化的玩家不在其中。
     */
    private fun RoundTotal?.linesByPlayerId(): Map<Uuid, List<SettlementPaymentReason>> = this?.players
        ?.filter { it.lines.isNotEmpty() }
        ?.associate { it.playerId to it.lines }
        .orEmpty()

    /**
     * 依序列出的胡牌接續編號贏家。
     *
     * @param shown 依序列出詳情的胡牌結算。
     * @return 標上贏家順序與總數的結算。
     */
    private fun numbered(shown: List<WinSettlementPresentationRequest>): List<WinSettlementPresentationRequest> {
        val total = shown.sumOf { it.winners.size }
        var next = 1
        return shown.map { request ->
            request.copy(firstWinnerPosition = next, winnerTotal = total).also { next += request.winners.size }
        }
    }

    /**
     * 較早的胡牌只列贏家詳情；沒有贏家詳情可列的不再顯示。
     *
     * @param earlier 較早的胡牌結算。
     * @return 依序呈現的結算。
     */
    private fun detailsOnly(earlier: List<WinSettlementPresentationRequest>): List<WinSettlementPresentationRequest> = earlier
        .filter { it.includesWinnerDetails }
        .map { it.copy(includesScoreRanking = false) }

    /**
     * 結算前的分數與名次改成本局第一筆結算之前。
     *
     * @param roundStart 本局第一筆結算的排行。
     * @return 合計的排行玩家。
     */
    private fun ScoreRankingPlayer.fromRoundStart(roundStart: List<ScoreRankingPlayer>): ScoreRankingPlayer {
        val first = roundStart.first { it.playerId == playerId }
        return copy(previousScore = first.previousScore, previousRank = first.previousRank)
    }
}
