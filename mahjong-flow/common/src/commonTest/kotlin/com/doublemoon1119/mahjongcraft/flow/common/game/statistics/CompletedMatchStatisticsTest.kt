package com.doublemoon1119.mahjongcraft.flow.common.game.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsEnding
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemCount
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemKind
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.RoundWinRecord
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsContribution
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsParticipant
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWinRecord
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWonHand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證整場對局的和牌結算怎麼算成每位玩家的對局數據。 */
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

    /** 同一局的動作算一次，符合的和牌每次都算，和牌的數值加總並記下次數，沒有列入的比例為 0，沒有和牌時沒有平均值。 */
    @Test
    fun `registered items are counted by their kind`() {
        val statistics = calculate(
            contributions = listOf(
                StatisticsContribution(first, CALLED, roundSerial = 0),
                StatisticsContribution(first, CALLED, roundSerial = 0),
                StatisticsContribution(first, CALLED, roundSerial = 3),
                StatisticsContribution(first, POINTS, roundSerial = 1, amount = 1_000),
                StatisticsContribution(first, POINTS, roundSerial = 1, amount = 8_000),
                StatisticsContribution(second, BUSTED, roundSerial = 3),
                StatisticsContribution(first, BIG_WINS, roundSerial = 1, amount = 1),
                StatisticsContribution(first, BIG_WINS, roundSerial = 1, amount = 1),
                StatisticsContribution(second, "test:unregistered", roundSerial = 3),
            ),
        )

        assertEquals(
            expected = mapOf(
                first to mapOf(CALLED to PlayerStatisticsItemCount(2, 4), POINTS to PlayerStatisticsItemCount(9_000, 2), BUSTED to PlayerStatisticsItemCount(0, 1), BIG_WINS to PlayerStatisticsItemCount(2, 2)),
                second to mapOf(CALLED to PlayerStatisticsItemCount(0, 4), BUSTED to PlayerStatisticsItemCount(1, 1)),
            ),
            actual = statistics.players.associate { it.playerId to it.items },
        )
    }

    /** 每次和牌的條目各累計一次，大小相同時最大的和牌取較晚的一次。 */
    @Test
    fun `patterns add up and the later of two equal wins is the largest`() {
        val hands = listOf(3 to 100, 8 to 200, 8 to 300, 5 to 900).map { (size, points) ->
            StatisticsWonHand(size = size, points = points, standingTiles = emptyList(), winningTile = null, melds = emptyList(), detailFields = emptyList())
        }

        val statistics = calculate(
            winRecords = hands.mapIndexed { index, hand -> StatisticsWinRecord(first, setOf("test:a", "test:b$index"), hand) } +
                StatisticsWinRecord(ai, setOf("test:a"), hands[0].copy(size = 99)),
        ).players.associateBy { it.playerId }

        assertEquals(mapOf("test:a" to 4, "test:b0" to 1, "test:b1" to 1, "test:b2" to 1, "test:b3" to 1), statistics.getValue(first).patternCounts)
        assertEquals(hands[2], statistics.getValue(first).largestWin)
        assertEquals(null, statistics.getValue(second).largestWin)
    }

    /**
     * 計算打了四局的對局。
     *
     * @param wins 和牌結算。
     * @param contributions 列入統計項目的內容。
     * @param winRecords 各次和牌的內容。
     * @return 對局數據。
     */
    private fun calculate(
        vararg wins: RoundWinRecord,
        contributions: List<StatisticsContribution> = emptyList(),
        winRecords: List<StatisticsWinRecord> = emptyList(),
    ): CompletedMatchStatistics = CompletedMatchStatistics.calculate(
        matchId = matchId,
        ruleModuleId = "test:rule",
        endedAtEpochMillis = 1L,
        participants = listOf(StatisticsParticipant(first, isAi = false), StatisticsParticipant(second, isAi = false), StatisticsParticipant(ai, isAi = true)),
        wins = wins.toList(),
        contributions = contributions,
        winRecords = winRecords,
        result = MatchStatisticsEnding.Completed(
            roundCount = 4,
            finalRanksByPlayerId = mapOf(first to 1, ai to 2, second to 3),
            finalScoresByPlayerId = mapOf(first to 300, ai to 0, second to -300),
            itemKinds = if (contributions.isEmpty()) emptyMap() else ITEM_KINDS,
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

    private companion object {
        /** 以局數計算比例的項目。 */
        const val CALLED = "test:called"

        /** 和牌的平均項目。 */
        const val POINTS = "test:points"

        /** 以對局數計算比例的項目。 */
        const val BUSTED = "test:busted"

        /** 計算和牌次數的項目。 */
        const val BIG_WINS = "test:big_wins"

        /** 測試規則的項目。 */
        val ITEM_KINDS = mapOf(
            CALLED to PlayerStatisticsItemKind.ROUND_SHARE,
            POINTS to PlayerStatisticsItemKind.WIN_AVERAGE,
            BUSTED to PlayerStatisticsItemKind.MATCH_SHARE,
            BIG_WINS to PlayerStatisticsItemKind.WIN_COUNT,
        )
    }
}
