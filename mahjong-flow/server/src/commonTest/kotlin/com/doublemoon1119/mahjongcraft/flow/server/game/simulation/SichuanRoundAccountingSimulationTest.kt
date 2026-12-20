package com.doublemoon1119.mahjongcraft.flow.server.game.simulation

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.registerBuiltInAiStrategies
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanGameLength
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 四川麻將和牌後繼續的整場對局，以正式流程檢查本局分數變化紀錄。
 *
 * - 開始記錄之後，每筆寫入接受的即時收付（例如槓錢）都依原因與金額記進那位玩家的收付。
 * - 每一次寫入的對局存檔再讀回，本局紀錄與局完成摘要不變，所以本局中途停機再讀檔也能接著記錄。
 * - 本局結束時記下的整局合計與結束本局的寫入中的整局合計事實相同。
 * - 每一次和牌的結算事實只寫一次，本局結束時不會再寫一次先前的和牌，所以依和牌結算給的成就每次和牌只給一次。
 */
class SichuanRoundAccountingSimulationTest {
    /** 血戰到底與血流成河各打數場，檢查每筆即時收付都記下、存讀不變，且整局合計寫進牌譜。 */
    @Test
    fun `round accounting follows every payment and survives a save and load`() = runTest {
        val codec = AuthoritativeStatePersistenceCodec(
            registries = bundledPersistenceRegistries(),
            componentValidator = bundledComponentValidator(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )
        val roundTrip: (Game) -> Unit = { game ->
            val restored = assertNotNull(codec.decode(codec.encode(rooms = emptyList(), games = listOf(game))).games[game.id])
            assertEquals(game.roundAccounting, restored.roundAccounting)
            assertEquals(game.roundCompletion, restored.roundCompletion)
        }
        var recordedPayments = 0
        var roundTotals = 0
        var roundsWithSeveralWins = 0
        CONFIGS.forEach { config ->
            SEEDS.forEach { seed ->
                var runtime: SimulationRuntime? = null
                val simulator = MatchSimulator(config, onGameWritten = roundTrip) { registry, started ->
                    registerBuiltInAiStrategies(registry)
                    runtime = started
                }
                val result = simulator.play(LINEUP, seed = seed)
                assertNull(result.failure, result.failure?.describe())
                val transactions = assertNotNull(runtime).gameRepository.committedFacts

                transactions.forEach { committed ->
                    val before = committed.previousGame?.roundAccounting ?: return@forEach
                    val after = committed.game?.roundAccounting
                    committed.facts.mapNotNull { it.fact as? HistoryFact.ActionScored }.forEach { payment ->
                        val recorded = assertNotNull(after, "Payment ${payment.reasonId} dropped the round accounting")
                        payment.scoreDeltas.filterValues { it != 0 }.forEach { (playerId, delta) ->
                            val added = recorded.linesByPlayerId[playerId].orEmpty().drop(before.linesByPlayerId[playerId].orEmpty().size)
                            assertTrue(SettlementPaymentReason(payment.reasonId, delta) in added, "Payment ${payment.reasonId} $delta to $playerId was not recorded: $added")
                            recordedPayments++
                        }
                    }
                }
                transactions.forEach { committed ->
                    val stored = committed.game?.roundCompletion?.roundTotal?.takeIf { committed.previousGame?.roundCompletion?.roundTotal == null } ?: return@forEach
                    val facts = committed.facts.mapNotNull { it.fact as? HistoryFact.RoundTotalSettled }
                    assertEquals(listOf(stored), facts.map { it.total })
                    roundTotals++
                }
                val winsByRound = transactions.flatMap { committed ->
                    val round = committed.previousGame?.tableState?.roundSerial ?: return@flatMap emptyList()
                    committed.facts.mapNotNull { it.fact as? HistoryFact.WinSettled }.flatMap { win ->
                        win.winDetails.map { details -> Triple(round, win.winningTileId, details.playerId) }
                    }
                }
                assertEquals(winsByRound.distinct(), winsByRound, "A win settlement was written more than once")
                roundsWithSeveralWins += winsByRound.groupBy { it.first }.count { (_, wins) -> wins.size > 1 }
            }
        }
        assertTrue(recordedPayments > 0, "No payment happened while a round accounting was open")
        assertTrue(roundTotals > 0, "No round ended with a round total")
        assertTrue(roundsWithSeveralWins > 0, "No round continued after a win")
    }

    private companion object {
        /** 四位玩家的策略：會槓牌的期望值策略與隨機策略都在桌上。 */
        val LINEUP = listOf(BuiltInAiStrategyKeys.BEGINNER, BuiltInAiStrategyKeys.INTERMEDIATE, BuiltInAiStrategyKeys.ADVANCED, RandomAiStrategy.KEY)

        /** 打的玩法：和牌後繼續的兩種。 */
        val CONFIGS = listOf(
            SichuanRuleConfig(gameLength = SichuanGameLength(totalRounds = 4), afterWin = SichuanAfterWin.BLOOD_BATTLE),
            SichuanRuleConfig(gameLength = SichuanGameLength(totalRounds = 4), afterWin = SichuanAfterWin.BLOOD_FLOW),
        )

        /** 打的對局。每個數字決定一場不同的牌局。 */
        val SEEDS: List<Int> = (1..3).toList()
    }
}
