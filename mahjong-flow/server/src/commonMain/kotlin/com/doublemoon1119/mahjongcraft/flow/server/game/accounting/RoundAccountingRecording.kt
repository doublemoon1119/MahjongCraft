package com.doublemoon1119.mahjongcraft.flow.server.game.accounting

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.AppliedActionScoring
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundAccounting
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.logic.module.SettlementPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import kotlin.uuid.Uuid

/**
 * 本局分數變化紀錄（[Game.roundAccounting]）的寫入。
 *
 * - 第一筆留到本局結束列出的胡牌開始記錄，之前的分數變化都不記。
 * - 開始後的每一次胡牌結算與即時收付依先後各記一筆。
 */
object RoundAccountingRecording {
    /**
     * 記下本局繼續的這次胡牌。
     *
     * @param game 判定本局繼續、尚未清除這次結算的對局。
     * @param settlement 這次胡牌的結算。
     * @param keptForRoundEnd 這次結算是否留到本局結束列出。還沒開始記錄時，只有留下的結算會開始記錄。
     * @param reasonIds 規則的收付原因。
     * @return 記下後的紀錄。沒有開始記錄時為原本的值。
     */
    fun withContinuingWin(
        game: Game,
        settlement: WinSettlementPresentationRequest,
        keptForRoundEnd: Boolean,
        reasonIds: SettlementPaymentReasonIds,
    ): RoundAccounting? {
        val accounting = game.roundAccounting
            ?: if (keptForRoundEnd) RoundAccounting(startScores = settlement.ranking.players.associate { it.playerId to it.previousScore }) else null
        return accounting?.appendSettlement(settlement, reasonIds)
    }

    /**
     * 記下這次結算：每位玩家這一筆的分數變化取結算自己的前後分數；分數有變、卻沒有逐筆收付的玩家補上和牌、放槍或被自摸一筆。
     *
     * @param settlement 胡牌結算。
     * @param reasonIds 規則的收付原因。
     * @return 記下後的紀錄。
     */
    fun RoundAccounting.appendSettlement(settlement: WinSettlementPresentationRequest, reasonIds: SettlementPaymentReasonIds): RoundAccounting {
        val changes = settlement.ranking.players.associate { it.playerId to it.currentScore.toLong() - it.previousScore }
        val lines = settlement.ranking.players.associate { player ->
            val change = changes.getValue(player.playerId)
            val listed = settlement.paymentReasonsByPlayerId[player.playerId].orEmpty()
            player.playerId to when {
                listed.isNotEmpty() -> listed
                change == 0L || change !in Int.MIN_VALUE..Int.MAX_VALUE -> emptyList()
                else -> listOf(SettlementPaymentReason(reasonIds.winPayment(change.toInt(), settlement.isTsumo), change.toInt()))
            }
        }
        return append(changes, lines)
    }

    /**
     * 記下這筆寫入依先後套用的即時收付。還沒開始記錄時不記。
     *
     * @receiver 已寫入這些收付的候選對局。
     * @param payments 依套用先後排列的即時收付。
     * @return 記下後的對局。
     */
    fun Game.withActionPayments(payments: List<AppliedActionScoring>): Game {
        val accounting = roundAccounting ?: return this
        if (payments.isEmpty()) return this
        return copy(roundAccounting = payments.fold(accounting) { recorded, payment -> recorded.appendPayment(payment) })
    }

    /**
     * 記下一筆即時收付：每位玩家各列一筆這次收付的原因。放進供託的部分只算付出的玩家。
     *
     * @param payment 已套用的即時收付。
     * @return 記下後的紀錄。
     */
    private fun RoundAccounting.appendPayment(payment: AppliedActionScoring): RoundAccounting = append(
        scoreChanges = payment.scoreDeltas.mapValues { (_, delta) -> delta.toLong() },
        lines = payment.scoreDeltas.mapValues { (_, delta) -> listOf(SettlementPaymentReason(payment.reasonId, delta)) },
    )

    /**
     * 以胡牌結束本局時的整局合計：記下結束本局的這次胡牌後算出合計。
     *
     * @param game 以胡牌結束本局、尚未清除這次結算的對局。
     * @param settlement 結束本局的胡牌結算。
     * @param reasonIds 規則的收付原因。
     * @return 整局合計。本局沒有較早列出的胡牌時為 null。
     */
    fun totalAfterWin(game: Game, settlement: WinSettlementPresentationRequest, reasonIds: SettlementPaymentReasonIds): RoundTotal? = game.roundAccounting?.appendSettlement(settlement, reasonIds)?.totalOf(game, reasonIds)

    /**
     * 以胡牌以外的方式結束本局時的整局合計，例如流局或強制結束。
     *
     * - 有結束前的分數時（例如一般流局），結束本局這一筆的分數變化取結束前後的差，由 [lines] 說明；在這之前沒記下的分數變化另記一筆，
     *   不讓結束這一筆的收付把它蓋過。
     * - 沒有時（例如中途流局或強制結束），還沒記下的分數變化都算成結束本局的這一筆，由 [lines] 說明。
     *
     * @param game 已寫入結束本局結算的對局。
     * @param lines 結束本局這一筆的收付，例如流局結算與它的額外收付。沒有時為空。
     * @param reasonIds 規則的收付原因。
     * @param scoresBeforeEnd 結束本局這一筆套用之前的分數。沒有時為 null。
     * @return 整局合計。本局沒有較早列出的胡牌時為 null。
     */
    fun totalAfterRoundEnd(
        game: Game,
        lines: Map<Uuid, List<SettlementPaymentReason>>,
        reasonIds: SettlementPaymentReasonIds,
        scoresBeforeEnd: Map<Uuid, Int>? = null,
    ): RoundTotal? {
        val accounting = game.roundAccounting ?: return null
        val settled = game.tableState.players.associate { it.id to it.score }
        val ended = if (scoresBeforeEnd == null) {
            accounting.append(accounting.unrecordedChanges(settled), lines)
        } else {
            val endChanges = settled.mapValues { (playerId, score) -> score.toLong() - scoresBeforeEnd.getValue(playerId) }
            accounting.append(accounting.unrecordedChanges(scoresBeforeEnd), emptyMap()).append(endChanges, lines)
        }
        return ended.totalOf(game, reasonIds)
    }

    /**
     * 依對局目前的分數算出合計。
     *
     * @param game 已寫入結束本局結算的對局。
     * @param reasonIds 規則的收付原因。
     * @return 整局合計。
     */
    private fun RoundAccounting.totalOf(game: Game, reasonIds: SettlementPaymentReasonIds): RoundTotal = total(
        playerOrder = game.tableState.players.map { it.id },
        settledScores = game.tableState.players.associate { it.id to it.score },
        winPaymentReasonIds = reasonIds.winPayments,
    )

    /**
     * 結束本局的寫入記下整局合計的牌譜事實，讓回放顯示與當下相同的合計。
     *
     * @param summary 本局結算摘要。
     * @return 牌譜事實草稿。沒有整局合計時為空清單。
     */
    fun totalHistoryDrafts(summary: RoundCompletionSummary): List<HistoryEventDraft> {
        val total = summary.roundTotal ?: return emptyList()
        return listOf(HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.RoundTotalSettled(outcomeId = summary.outcomeId, total = total)))
    }
}
