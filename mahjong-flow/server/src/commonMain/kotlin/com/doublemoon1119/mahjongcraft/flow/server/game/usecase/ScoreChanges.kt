package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import kotlin.uuid.Uuid

/**
 * 把一次結算的多筆點數變動合併後套用到玩家分數，例如規則的流局收付加上供託與本場的額外收付。
 *
 * 合併與套用都用 [Long] 計算，不會在中途繞回。合併後每位玩家的變動量以及套用後的分數都必須在 [Int] 範圍內，
 * 否則以規則錯誤中止對局。
 */
internal object ScoreChanges {
    /**
     * 合併後的變動與套用後的玩家。
     *
     * @property players 套用變動後的玩家，順序與傳入相同。
     * @property deltas 每位玩家合併後的變動量，包含任一筆變動提到的所有玩家。
     */
    data class Applied(
        val players: List<MahjongPlayer>,
        val deltas: Map<Uuid, Int>,
    )

    /**
     * 合併多筆點數變動並套用到玩家分數。
     *
     * @param ruleId 提供這些變動的規則模組，用於診斷訊息。
     * @param players 套用前的本場玩家。
     * @param changes 要合併的點數變動，以玩家識別碼索引。不在 [players] 中的玩家只計入 [Applied.deltas]。
     * @return 合併後的變動與套用後的玩家。
     * @throws RuleContractViolationException 合併後的變動量或套用後的分數超出 [Int] 範圍時。
     */
    fun apply(
        ruleId: String,
        players: List<MahjongPlayer>,
        vararg changes: Map<Uuid, Int>,
    ): Applied {
        val merged = linkedMapOf<Uuid, Long>()
        changes.forEach { change -> change.forEach { (playerId, delta) -> merged[playerId] = (merged[playerId] ?: 0L) + delta } }
        val deltas = merged.mapValues { (playerId, delta) -> requireIntRange(ruleId = ruleId, value = delta) { "score change of $playerId" } }
        val updated = players.map { player ->
            val delta = merged[player.id] ?: return@map player
            player.copy(score = requireIntRange(ruleId = ruleId, value = player.score.toLong() + delta) { "score of ${player.id}" })
        }
        return Applied(players = updated, deltas = deltas)
    }

    /**
     * 確認數值在 [Int] 範圍內。
     *
     * @param ruleId 提供這個數值的規則模組，用於診斷訊息。
     * @param value 要檢查的數值。
     * @param subject 數值的描述，用於診斷訊息。
     * @return 轉成 [Int] 的數值。
     * @throws RuleContractViolationException 超出 [Int] 範圍時。
     */
    inline fun requireIntRange(ruleId: String, value: Long, subject: () -> String): Int {
        if (value !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
                diagnostic = "Scores from rule $ruleId overflow: ${subject()} would be $value",
            )
        }
        return value.toInt()
    }
}
