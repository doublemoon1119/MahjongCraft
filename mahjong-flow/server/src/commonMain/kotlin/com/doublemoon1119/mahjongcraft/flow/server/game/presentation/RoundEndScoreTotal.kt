package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.logic.module.SettlementPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import kotlin.uuid.Uuid

/**
 * 本局結束時一併列出本局多筆結算的呈現：每筆胡牌的贏家詳情照順序列出，分數排行只在最後列一次整局合計。
 *
 * - 合計排行：結算前的分數與名次取本局第一筆結算之前，結算後取最後一筆之後。
 * - 收付條列：依結算先後接起每筆結算的收付，同一原因在不同結算各列一筆。
 *   - 胡牌結算不列只有和牌、放槍或被自摸一筆的玩家（見 [WinSettlementPresentationRequestFactory.itemizePayments]），合計時
 *     補回那一筆：收入補和牌，支出在自摸時補被自摸、榮和時補放槍。
 *   - 某筆結算沒有逐筆資料、又不是胡牌結算的玩家，合計時不列收付，只列分數變化。
 *   - 合計後仍只有和牌、放槍或被自摸一筆的玩家不列。
 *   - 收付加起來不等於合計排行的分數變化的玩家不列，只列分數變化，例如兩次胡牌之間有槓的即時收付。
 * - 較早的胡牌只列贏家詳情；沒有贏家詳情可列的較早胡牌不再單獨顯示，分數照樣算進合計。
 * - 有列出詳情的贏家依序接續編號，面板標題可以標出目前是第幾位、共幾位。
 */
object RoundEndScoreTotal {
    /**
     * 本局以胡牌結束時的結算。
     *
     * @param earlier 本局較早的胡牌結算，依胡牌先後排列。
     * @param final 結束本局的胡牌結算。
     * @param reasonIds 規則的收付原因。
     * @return 依序呈現的較早胡牌，以及排行改成整局合計的最後一筆。沒有較早的胡牌時原樣回傳。
     */
    fun ofWins(
        earlier: List<WinSettlementPresentationRequest>,
        final: WinSettlementPresentationRequest,
        reasonIds: SettlementPaymentReasonIds,
    ): Pair<List<WinSettlementPresentationRequest>, WinSettlementPresentationRequest> {
        if (earlier.isEmpty()) return earlier to final
        val segments = earlier.map { it.segment(reasonIds) } + final.segment(reasonIds)
        val reasons = combinedReasons(segments, reasonIds)
        val total = final.copy(
            ranking = ScoreRankingPresentation(final.ranking.players.map { it.fromRoundStart(earlier.first().ranking.players) }),
            paymentReasonsByPlayerId = reasons,
        )
        if (!total.includesWinnerDetails) return numbered(detailsOnly(earlier)) to total
        val numbered = numbered(detailsOnly(earlier) + total)
        return numbered.dropLast(1) to numbered.last()
    }

    /**
     * 本局以流局結束、之前有人胡牌時的結算。
     *
     * @param request 流局結算。
     * @param reasonIds 規則的收付原因。
     * @return 較早的胡牌只列贏家詳情、排行改成整局合計的流局結算。沒有較早的胡牌時原樣回傳。
     */
    fun ofDraw(request: ExhaustiveDrawSettlementPresentationRequest, reasonIds: SettlementPaymentReasonIds): ExhaustiveDrawSettlementPresentationRequest {
        val earlier = request.earlierWinSettlements
        if (earlier.isEmpty()) return request
        val draw = Segment(
            players = request.players.map { it.ranking },
            reasons = request.players.associate { it.ranking.playerId to it.paymentReasons },
            fallbackReasonId = null,
        )
        val reasons = combinedReasons(earlier.map { it.segment(reasonIds) } + draw, reasonIds)
        return request.copy(
            players = request.players.map { player ->
                player.copy(
                    ranking = player.ranking.fromRoundStart(earlier.first().ranking.players),
                    paymentReasons = reasons[player.ranking.playerId].orEmpty(),
                )
            },
            earlierWinSettlements = numbered(detailsOnly(earlier)),
        )
    }

    /**
     * 一筆結算的分數變化與收付。
     *
     * @property players 這筆結算前後的分數。
     * @property reasons 逐筆列出的收付。
     * @property fallbackReasonId 依分數變化決定分數有變、卻沒有逐筆資料的玩家補上的原因。為 null 時不補，這位玩家合計時不列收付。
     */
    private class Segment(
        val players: List<ScoreRankingPlayer>,
        val reasons: Map<Uuid, List<SettlementPaymentReason>>,
        val fallbackReasonId: ((Int) -> String)?,
    )

    /**
     * 胡牌結算當成合計的一段。
     *
     * @param reasonIds 規則的收付原因。
     * @return 沒有逐筆資料的玩家補上和牌、放槍或被自摸的一段。
     */
    private fun WinSettlementPresentationRequest.segment(reasonIds: SettlementPaymentReasonIds): Segment = Segment(
        players = ranking.players,
        reasons = paymentReasonsByPlayerId,
        fallbackReasonId = { change -> reasonIds.winPayment(change, isTsumo) },
    )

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

    /**
     * 依結算先後接起每位玩家的收付。
     *
     * @param segments 依先後排列的各筆結算。
     * @param reasonIds 規則的收付原因。
     * @return 需要逐筆說明的玩家的收付。
     */
    private fun combinedReasons(segments: List<Segment>, reasonIds: SettlementPaymentReasonIds): Map<Uuid, List<SettlementPaymentReason>> = segments.last().players.mapNotNull { player ->
        val lines = mutableListOf<SettlementPaymentReason>()
        val itemized = segments.all { segment ->
            val ranked = segment.players.first { it.playerId == player.playerId }
            val change = ranked.currentScore - ranked.previousScore
            val listed = segment.reasons[player.playerId].orEmpty()
            val fallback = segment.fallbackReasonId
            when {
                listed.isNotEmpty() -> lines += listed
                change == 0 -> Unit
                fallback != null -> lines += SettlementPaymentReason(fallback(change), change)
                else -> return@all false
            }
            true
        }
        val onlyWin = lines.singleOrNull()?.reasonId in reasonIds.winPayments
        val spanChange = player.currentScore.toLong() - segments.first().players.first { it.playerId == player.playerId }.previousScore
        val reconciles = lines.sumOf { it.amount.toLong() } == spanChange
        (player.playerId to lines.toList()).takeIf { itemized && reconciles && lines.isNotEmpty() && !onlyWin }
    }.toMap()
}
