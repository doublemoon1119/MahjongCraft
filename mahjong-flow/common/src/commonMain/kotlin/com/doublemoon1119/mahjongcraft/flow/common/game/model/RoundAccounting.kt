package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotalPlayer
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import kotlin.uuid.Uuid

/**
 * 本局從第一筆留到本局結束列出的胡牌起，依先後記下的每一筆分數變化，供本局結束時的整局合計使用。
 *
 * 每一筆是一次結算或一次即時收付，例如胡牌、槓的即時收付或流局結算。
 *
 * @property startScores 第一筆列出的胡牌結算之前，每位玩家的分數。
 * @property changesByPlayerId 每位玩家記下的分數變化合計。
 * @property linesByPlayerId 每位玩家依先後列出的收付。
 * @property unexplainedPlayerIds 有某一筆分數變化沒有完整收付說明的玩家。合計時只列分數變化。
 */
data class RoundAccounting(
    val startScores: Map<Uuid, Int>,
    val changesByPlayerId: Map<Uuid, Long> = emptyMap(),
    val linesByPlayerId: Map<Uuid, List<SettlementPaymentReason>> = emptyMap(),
    val unexplainedPlayerIds: Set<Uuid> = emptySet(),
) {
    init {
        require(startScores.isNotEmpty()) { "Round accounting must start with the players' scores" }
        require(changesByPlayerId.keys.all { it in startScores }) { "Round accounting changes must belong to the players" }
        require(linesByPlayerId.keys.all { it in startScores }) { "Round accounting lines must belong to the players" }
        require(unexplainedPlayerIds.all { it in startScores }) { "Round accounting unexplained players must belong to the players" }
    }

    /**
     * 記下一筆分數變化。這一筆的收付加起來不等於某位玩家這一筆的分數變化時，這位玩家之後只列分數變化。
     *
     * @param scoreChanges 這一筆每位玩家的分數變化。沒有列出的玩家沒有變化。
     * @param lines 這一筆說明分數變化的收付。
     * @return 記下這一筆後的紀錄。
     */
    fun append(scoreChanges: Map<Uuid, Long>, lines: Map<Uuid, List<SettlementPaymentReason>>): RoundAccounting {
        val unexplained = startScores.keys.filter { playerId ->
            val listed = lines[playerId].orEmpty()
            listed.sumOf { it.amount.toLong() } != (scoreChanges[playerId] ?: 0L)
        }
        return copy(
            changesByPlayerId = startScores.keys.associateWith { playerId ->
                (changesByPlayerId[playerId] ?: 0L) + (scoreChanges[playerId] ?: 0L)
            }.filterValues { it != 0L },
            linesByPlayerId = startScores.keys.associateWith { playerId ->
                linesByPlayerId[playerId].orEmpty() + lines[playerId].orEmpty()
            }.filterValues { it.isNotEmpty() },
            unexplainedPlayerIds = unexplainedPlayerIds + unexplained,
        )
    }

    /**
     * 從開始記錄到 [settledScores] 之間還沒記下的分數變化，例如以流局結束本局的結算。
     *
     * @param settledScores 每位玩家目前的分數。
     * @return 每位玩家還沒記下的分數變化。
     */
    fun unrecordedChanges(settledScores: Map<Uuid, Int>): Map<Uuid, Long> = startScores.keys.associateWith { playerId ->
        settledScores.getValue(playerId).toLong() - startScores.getValue(playerId) - (changesByPlayerId[playerId] ?: 0L)
    }

    /**
     * 本局結束時的整局合計。
     *
     * 收付說明完整、加起來等於分數變化，而且不只一筆和牌類收付的玩家列出收付；其他玩家只列分數變化。
     *
     * @param playerOrder 玩家的座位順序。
     * @param settledScores 本局結束時每位玩家的分數。
     * @param winPaymentReasonIds 和牌、放槍或被自摸這類只說明胡牌本身的收付原因。
     * @return 整局合計。
     */
    fun total(playerOrder: List<Uuid>, settledScores: Map<Uuid, Int>, winPaymentReasonIds: Set<String>): RoundTotal = RoundTotal(
        players = playerOrder.map { playerId ->
            val previous = startScores.getValue(playerId)
            val current = settledScores.getValue(playerId)
            val lines = linesByPlayerId[playerId].orEmpty()
            val reconciles = lines.sumOf { it.amount.toLong() } == current.toLong() - previous
            val onlyWin = lines.singleOrNull()?.reasonId in winPaymentReasonIds
            val itemized = playerId !in unexplainedPlayerIds && reconciles && lines.isNotEmpty() && !onlyWin
            RoundTotalPlayer(playerId = playerId, previousScore = previous, currentScore = current, lines = if (itemized) lines else emptyList())
        },
    )
}
