package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import kotlin.uuid.Uuid

/**
 * 驗證規則回傳的和牌結算，並算出每位玩家套用後的分數。自摸、榮和、搶槓與規則選擇成立的和牌共用。
 *
 * 每筆結算必須符合 [WinSettlementResult] 的契約，否則以規則錯誤中止對局，不改寫成其他結果：
 * - 付款者都是本場玩家，而且不是這筆的贏家本人。
 * - 付款金額都是正數。
 * - 贏家所得等於付款總額。
 * - 合併所有結算與額外收付後，每位玩家的變動量與最終分數仍在 [Int] 範圍內。
 */
internal object WinSettlementScores {
    /**
     * 驗證和牌結算，合併額外收付後算出新分數。
     *
     * @param ruleId 回傳結算的規則模組，用於診斷訊息。
     * @param players 套用結算前的本場玩家。
     * @param settlements 以贏家識別碼索引的和牌結算。
     * @param extraDeltas 已驗證的額外收付，例如場上供託與連莊點數。
     * @return 分數有變動的玩家及其新分數。
     * @throws RuleContractViolationException 結算違反契約，或變動量、最終分數超出範圍時。
     */
    fun resolve(
        ruleId: String,
        players: List<MahjongPlayer>,
        settlements: Map<Uuid, WinSettlementResult>,
        extraDeltas: Map<Uuid, Int> = emptyMap(),
    ): Map<Uuid, Int> {
        fun violation(detail: String): Nothing = throw RuleContractViolationException(
            reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
            diagnostic = "Win settlement from rule $ruleId is invalid: $detail",
        )

        val playerIds = players.mapTo(mutableSetOf()) { it.id }
        val deltas = mutableMapOf<Uuid, Long>()
        settlements.forEach { (winnerId, settlement) ->
            if (winnerId !in playerIds) violation("winner $winnerId is not in the game")
            settlement.paymentsByPlayerId.forEach { (payerId, amount) ->
                if (payerId !in playerIds) violation("payer $payerId of $winnerId is not in the game")
                if (payerId == winnerId) violation("winner $winnerId pays its own win")
                if (amount <= 0) violation("payment $amount from $payerId to $winnerId is not positive")
                deltas[payerId] = (deltas[payerId] ?: 0L) - amount
            }
            val paid = settlement.paymentsByPlayerId.values.sumOf { it.toLong() }
            if (settlement.totalGained.toLong() != paid) {
                violation("$winnerId gains ${settlement.totalGained} but payments total $paid")
            }
            deltas[winnerId] = (deltas[winnerId] ?: 0L) + settlement.totalGained
        }
        extraDeltas.forEach { (playerId, delta) -> deltas[playerId] = (deltas[playerId] ?: 0L) + delta }
        return players.mapNotNull { player ->
            val delta = deltas[player.id]?.takeIf { it != 0L } ?: return@mapNotNull null
            ScoreChanges.requireIntRange(ruleId = ruleId, value = delta) { "score change of ${player.id}" }
            player.id to ScoreChanges.requireIntRange(ruleId = ruleId, value = player.score.toLong() + delta) { "score of ${player.id}" }
        }.toMap()
    }
}
