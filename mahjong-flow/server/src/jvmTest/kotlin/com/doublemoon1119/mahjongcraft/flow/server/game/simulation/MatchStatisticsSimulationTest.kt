package com.doublemoon1119.mahjongcraft.flow.server.game.simulation

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.registerBuiltInAiStrategies
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsEnding
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsParticipant
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanGameLength
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 以各規則的整場對局，比對由提交事實算出的戰績與每局最終桌況上看得到的和牌、放銃。 */
class MatchStatisticsSimulationTest {
    /** 四人日麻。 */
    @Test
    fun `riichi statistics match the tables`() = verify(RiichiRuleConfig(gameLength = RiichiGameLength.East))

    /** 三人日麻。 */
    @Test
    fun `three-player riichi statistics match the tables`() = verify(ThreePlayerRiichiRuleConfig(gameLength = RiichiGameLength.East), playerCount = 3)

    /** 台灣麻將。 */
    @Test
    fun `Taiwan statistics match the tables`() = verify(TaiwanRuleConfig(gameLength = TaiwanGameLength.East))

    /** 四川麻將血流成河，同一位玩家在一局中可以和牌很多次。 */
    @Test
    fun `Sichuan statistics match the tables`() = verify(
        config = SichuanRuleConfig(gameLength = SichuanGameLength(totalRounds = 4), afterWin = SichuanAfterWin.BLOOD_FLOW),
        expectsRepeatedWins = true,
    )

    /** 國標麻將。 */
    @Test
    fun `Guobiao statistics match the tables`() = verify(GuobiaoRuleConfig(gameLength = GuobiaoGameLength.OneWind))

    /** 香港麻將。 */
    @Test
    fun `Hong Kong statistics match the tables`() = verify(HongKongRuleConfig(gameLength = HongKongGameLength.OneWind))

    /**
     * 打一場對局並比對戰績。
     *
     * @param config 規則設定。
     * @param playerCount 玩家人數。
     * @param expectsRepeatedWins 這場是否一定有玩家在同一局和牌超過一次。
     */
    private fun verify(config: MahjongRuleConfig, playerCount: Int = 4, expectsRepeatedWins: Boolean = false) = runTest {
        var started: SimulationRuntime? = null
        val simulator = MatchSimulator(config) { registry, runtime ->
            registerBuiltInAiStrategies(registry)
            started = runtime
        }
        val result = simulator.play(List(playerCount) { BuiltInAiStrategyKeys.BEGINNER }, seed = SEED)
        assertNull(result.failure, result.failure?.describe())
        val runtime = assertNotNull(started)

        val updates = runtime.gameRepository.committedFacts.mapNotNull(MatchStatisticsProjector(runtime.moduleRegistry)::project)
        val ending = assertIs<MatchStatisticsEnding.Completed>(updates.last().ending)
        val wins = updates.mapNotNull { it.win }
        val statistics = CompletedMatchStatistics.calculate(
            matchId = updates.last().matchId,
            ruleModuleId = updates.last().ruleModuleId,
            endedAtEpochMillis = 0L,
            participants = result.strategyKeysByPlayer.keys.map { StatisticsParticipant(it, isAi = false) },
            wins = wins,
            result = ending,
        )

        assertEquals(result.rounds.size, statistics.roundCount)
        assertEquals(result.placementsByPlayer, statistics.players.associate { it.playerId to it.finalRank })
        assertEquals(result.countRounds { it.won }, statistics.players.associate { it.playerId to it.wonRoundCount })
        assertEquals(result.countRounds { it.dealtIn }, statistics.players.associate { it.playerId to it.dealtInRoundCount })
        assertTrue(wins.isNotEmpty(), "The match has no win to compare")
        if (expectsRepeatedWins) {
            val winsPerRound = wins.flatMap { win -> win.winnerIds.map { win.roundSerial to it } }.groupingBy { it }.eachCount()
            assertTrue(winsPerRound.values.any { it > 1 }, "Nobody won twice in one round")
        }
    }

    /**
     * 計算每位玩家符合條件的局數。
     *
     * @param matches 這位玩家這一局的結果是否符合條件。
     * @return 以玩家 UUID 索引的局數。
     */
    private fun MatchResult.countRounds(matches: (SeatRoundResult) -> Boolean): Map<Uuid, Int> = strategyKeysByPlayer.keys.associateWith { playerId ->
        rounds.count { seats -> seats.any { it.playerId == playerId && matches(it) } }
    }

    private companion object {
        /** 決定牌局的數字。 */
        const val SEED = 7
    }
}
