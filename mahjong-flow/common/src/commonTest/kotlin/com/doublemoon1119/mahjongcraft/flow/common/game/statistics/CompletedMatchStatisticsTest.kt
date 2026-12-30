package com.doublemoon1119.mahjongcraft.flow.common.game.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsEnding
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.RoundWinRecord
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsParticipant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證整場對局的和牌結算怎麼算成每位玩家的戰績。 */
class CompletedMatchStatisticsTest {
    private val first = Uuid.random()
    private val second = Uuid.random()
    private val ai = Uuid.random()
    private val matchId = Uuid.random()

    /** 同一局和牌或放銃多次各算一局，不同局分開計算，AI 不列入。 */
    @Test
    fun `rounds are counted once however often a player wins or deals in`() {
        val statistics = calculate(
            win(round = 0, winners = setOf(first), selfDrawn = setOf(first)),
            win(round = 0, winners = setOf(first), discarders = setOf(second)),
            win(round = 0, winners = setOf(ai), discarders = setOf(second)),
            win(round = 2, winners = setOf(first, ai), discarders = setOf(second)),
            win(round = 3, winners = setOf(second), discarders = setOf(first)),
        )

        assertEquals(3, statistics.playerCount)
        assertEquals(4, statistics.roundCount)
        assertEquals(
            expected = listOf(
                PlayerMatchStatistics(playerId = first, wonRoundCount = 2, selfDrawnRoundCount = 1, dealtInRoundCount = 1, finalRank = 1, finalScore = 300),
                PlayerMatchStatistics(playerId = second, wonRoundCount = 1, selfDrawnRoundCount = 0, dealtInRoundCount = 2, finalRank = 3, finalScore = -300),
            ),
            actual = statistics.players,
        )
    }

    /** 沒有人和牌的對局仍有名次與局數。 */
    @Test
    fun `a match without wins still counts`() {
        assertEquals(listOf(0, 0), calculate().players.map { it.wonRoundCount })
        assertEquals(listOf(1, 3), calculate().players.map { it.finalRank })
    }

    /**
     * 計算打了四局的對局。
     *
     * @param wins 和牌結算。
     * @return 對局戰績。
     */
    private fun calculate(vararg wins: RoundWinRecord): CompletedMatchStatistics = CompletedMatchStatistics.calculate(
        matchId = matchId,
        ruleModuleId = "test:rule",
        endedAtEpochMillis = 1L,
        participants = listOf(StatisticsParticipant(first, isAi = false), StatisticsParticipant(second, isAi = false), StatisticsParticipant(ai, isAi = true)),
        wins = wins.toList(),
        result = MatchStatisticsEnding.Completed(
            roundCount = 4,
            finalRanksByPlayerId = mapOf(first to 1, ai to 2, second to 3),
            finalScoresByPlayerId = mapOf(first to 300, ai to 0, second to -300),
        ),
    )

    /**
     * 建立一筆和牌結算。
     *
     * @param round 第幾局。
     * @param winners 和牌的玩家。
     * @param selfDrawn 自摸的玩家。
     * @param discarders 放銃的玩家。
     * @return 和牌結算。
     */
    private fun win(
        round: Int,
        winners: Set<Uuid>,
        selfDrawn: Set<Uuid> = emptySet(),
        discarders: Set<Uuid> = emptySet(),
    ) = RoundWinRecord(roundSerial = round, winnerIds = winners, selfDrawnWinnerIds = selfDrawn, discarderIds = discarders)
}
