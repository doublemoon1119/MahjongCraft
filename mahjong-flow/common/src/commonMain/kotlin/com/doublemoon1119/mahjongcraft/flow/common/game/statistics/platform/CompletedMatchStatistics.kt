package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 一場打完的對局中，每位真人玩家的對局數據。
 *
 * @property matchId 場次 UUID。
 * @property ruleModuleId 規則模組的 namespaced ID。
 * @property endedAtEpochMillis 對局結束時間的 UTC 毫秒時間戳。
 * @property playerCount 開局時的玩家人數，包含 AI。
 * @property roundCount 這場打了幾局。
 * @property players 開局時由真人操控的玩家。全部由 AI 操控時為空。
 */
@MahjongCraftPlatformApi
data class CompletedMatchStatistics(
    val matchId: Uuid,
    val ruleModuleId: String,
    val endedAtEpochMillis: Long,
    val playerCount: Int,
    val roundCount: Int,
    val players: List<PlayerMatchStatistics>,
) {
    init {
        require(roundCount > 0) { "A completed match must have a round" }
        require(players.size <= playerCount) { "Human players must not exceed the player count" }
        require(players.distinctBy { it.playerId }.size == players.size) { "Match statistics players must be unique" }
        require(players.all { it.wonRoundCount <= roundCount && it.dealtInRoundCount <= roundCount }) { "Counted rounds must not exceed the round count" }
    }

    /** 由對局記錄計算對局數據。 */
    @MahjongCraftPlatformApi
    companion object {
        /**
         * 由整場對局的和牌結算與最終結果計算每位真人玩家的對局數據。
         *
         * @param matchId 場次 UUID。
         * @param ruleModuleId 規則模組的 namespaced ID。
         * @param endedAtEpochMillis 對局結束時間的 UTC 毫秒時間戳。
         * @param participants 開局時的全部玩家。
         * @param wins 整場的和牌結算。
         * @param contributions 整場列入統計項目的內容。
         * @param winRecords 整場各次和牌的內容，依發生順序排列。
         * @param result 最終結果。
         * @return 這場對局的對局數據。
         */
        fun calculate(
            matchId: Uuid,
            ruleModuleId: String,
            endedAtEpochMillis: Long,
            participants: List<StatisticsParticipant>,
            wins: List<RoundWinRecord>,
            contributions: List<StatisticsContribution>,
            winRecords: List<StatisticsWinRecord>,
            result: MatchStatisticsEnding.Completed,
        ): CompletedMatchStatistics = CompletedMatchStatistics(
            matchId = matchId,
            ruleModuleId = ruleModuleId,
            endedAtEpochMillis = endedAtEpochMillis,
            playerCount = participants.size,
            roundCount = result.roundCount,
            players = participants.filterNot { it.isAi }.map { participant ->
                val playerId = participant.playerId
                val won = winRecords.filter { it.playerId == playerId }
                PlayerMatchStatistics(
                    playerId = playerId,
                    wonRoundCount = wins.countRounds { playerId in it.winnerIds },
                    selfDrawnRoundCount = wins.countRounds { playerId in it.selfDrawnWinnerIds },
                    dealtInRoundCount = wins.countRounds { playerId in it.discarderIds },
                    finalRank = result.finalRanksByPlayerId.getValue(playerId),
                    finalScore = result.finalScoresByPlayerId.getValue(playerId),
                    items = countItems(contributions.filter { it.playerId == playerId }, result),
                    patternCounts = won.flatMap { it.patternIds }.groupingBy { it }.eachCount(),
                    largestWin = won.map { it.hand }.reduceOrNull { largest, next -> if (next.size >= largest.size) next else largest },
                )
            },
        )

        /**
         * 累計一位玩家的統計項目。沒有登記的項目不列入。
         *
         * @param contributions 這位玩家整場列入的內容。
         * @param result 最終結果。
         * @return 以項目 ID 索引的累計。
         */
        private fun countItems(contributions: List<StatisticsContribution>, result: MatchStatisticsEnding.Completed): Map<String, PlayerStatisticsItemCount> {
            val byItem = contributions.groupBy { it.itemId }
            return buildMap {
                result.itemKinds.forEach { (itemId, kind) ->
                    val counted = byItem[itemId].orEmpty()
                    when (kind) {
                        PlayerStatisticsItemKind.ROUND_SHARE -> put(itemId, PlayerStatisticsItemCount(total = counted.distinctBy { it.roundSerial }.size.toLong(), base = result.roundCount.toLong()))
                        PlayerStatisticsItemKind.WIN_AVERAGE -> if (counted.isNotEmpty()) put(itemId, PlayerStatisticsItemCount(total = counted.sumOf { it.amount.toLong() }, base = counted.size.toLong()))
                        PlayerStatisticsItemKind.WIN_COUNT -> if (counted.isNotEmpty()) put(itemId, PlayerStatisticsItemCount(total = counted.size.toLong(), base = counted.size.toLong()))
                        PlayerStatisticsItemKind.MATCH_SHARE -> put(itemId, PlayerStatisticsItemCount(total = if (counted.isEmpty()) 0L else 1L, base = 1L))
                    }
                }
            }
        }

        /**
         * 計算有任何一筆結算符合條件的局數。
         *
         * @param matches 結算是否符合條件。
         * @return 局數。
         */
        private fun List<RoundWinRecord>.countRounds(matches: (RoundWinRecord) -> Boolean): Int = filter(matches).distinctBy { it.roundSerial }.size
    }
}
