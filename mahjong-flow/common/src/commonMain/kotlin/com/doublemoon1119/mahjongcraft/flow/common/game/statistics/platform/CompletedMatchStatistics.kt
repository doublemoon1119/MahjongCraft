package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 一場打完的對局中，每位真人玩家的戰績。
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

    /** 由對局記錄計算戰績。 */
    @MahjongCraftPlatformApi
    companion object {
        /**
         * 由整場對局的和牌結算與最終結果計算每位真人玩家的戰績。
         *
         * @param matchId 場次 UUID。
         * @param ruleModuleId 規則模組的 namespaced ID。
         * @param endedAtEpochMillis 對局結束時間的 UTC 毫秒時間戳。
         * @param participants 開局時的全部玩家。
         * @param wins 整場的和牌結算。
         * @param result 最終結果。
         * @return 這場對局的戰績。
         */
        fun calculate(
            matchId: Uuid,
            ruleModuleId: String,
            endedAtEpochMillis: Long,
            participants: List<StatisticsParticipant>,
            wins: List<RoundWinRecord>,
            result: MatchStatisticsEnding.Completed,
        ): CompletedMatchStatistics = CompletedMatchStatistics(
            matchId = matchId,
            ruleModuleId = ruleModuleId,
            endedAtEpochMillis = endedAtEpochMillis,
            playerCount = participants.size,
            roundCount = result.roundCount,
            players = participants.filterNot { it.isAi }.map { participant ->
                val playerId = participant.playerId
                PlayerMatchStatistics(
                    playerId = playerId,
                    wonRoundCount = wins.countRounds { playerId in it.winnerIds },
                    selfDrawnRoundCount = wins.countRounds { playerId in it.selfDrawnWinnerIds },
                    dealtInRoundCount = wins.countRounds { playerId in it.discarderIds },
                    finalRank = result.finalRanksByPlayerId.getValue(playerId),
                    finalScore = result.finalScoresByPlayerId.getValue(playerId),
                )
            },
        )

        /**
         * 計算有任何一筆結算符合條件的局數。
         *
         * @param matches 結算是否符合條件。
         * @return 局數。
         */
        private fun List<RoundWinRecord>.countRounds(matches: (RoundWinRecord) -> Boolean): Int = filter(matches).distinctBy { it.roundSerial }.size
    }
}
