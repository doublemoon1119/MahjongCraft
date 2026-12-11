package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInRuleModuleIds
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.logic.rules.taiwan.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.logic.rules.taiwan.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.internal.GameInitializer
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證開發用的換局指令只登記待進行的流局結算，結算與換局交給正式流程。 */
class EndRoundForNextRoundTest {
    /** 進行中的一局登記待流局結算，其餘狀態不變。 */
    @Test
    fun `a running round is scheduled for an exhaustive draw settlement`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val repository = componentValidatedGameRepository(store)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        val before = assertNotNull(store.getGame(tableState.id))

        val reply = endRoundForNextRound(tableId = tableState.id, gameRepository = repository, canEndAsExhaustiveDraw = { true })

        assertEquals("The round ends as an exhaustive draw; the next round follows the settlement", reply)
        val after = assertNotNull(store.getGame(tableState.id))
        assertEquals(
            expected = before.copy(pendingTransition = PendingGameTransition.SettleExhaustiveDraw, decisionRevision = before.decisionRevision + 1L),
            actual = after,
        )
    }

    /** 對局已結束、本局已結束或已結算、已有待轉移或規則選擇開著時不登記，對局維持原物件。 */
    @Test
    fun `a finished match, an ended or settled round, a pending transition or an open decision is left untouched`() = runTest {
        val blocked = listOf(
            "The match has already ended" to { game: Game -> game.copy(isMatchOver = true) },
            "This round has already been settled" to { game: Game ->
                game.copy(
                    roundCompletion = RoundCompletionSummary(
                        outcomeId = "test:exhaustive",
                        classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
                        beneficiaryPlayerIds = emptySet(),
                        transitionDirective = RoundTransitionDirective.PassToNextSeat,
                        settledScoresByPlayerId = game.tableState.players.associate { player -> player.id to player.score },
                        nextComboCountOverride = null,
                    ),
                )
            },
            "This round has already ended" to { game: Game ->
                val winnerId = game.tableState.players.first().id
                game.copy(tableState = game.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winnerId)))))
            },
            "A transition is already pending" to { game: Game -> game.copy(pendingTransition = PendingGameTransition.AdvanceRound) },
            "A transition is already pending" to { game: Game -> game.copy(pendingTransition = PendingGameTransition.SettleExhaustiveDraw) },
            "A rule decision is open" to { game: Game ->
                game.copy(
                    pendingRuleDecision = PendingRuleDecision.open(
                        step = RuleDecisionStep(stepId = "test:open", stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
                        timing = RuleDecisionTiming.DRAW_FOLLOW_UP,
                    ),
                )
            },
        )
        blocked.forEach { (message, block) ->
            val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true, startsInitializing = true)
            val repository = componentValidatedGameRepository(store)
            val tableState = FakeTableStateFactory.create()
            // 以載入放進權威狀態：這些是指令要擋下的狀態，不經本局收尾的登記。
            store.initializeVenueWrites {
                repository.setTableState(tableState)
                val current = requireNotNull(store.getGame(tableState.id))
                store.load(AuthoritativeStateSnapshot(games = mapOf(tableState.id to block(current))))
            }
            store.openVenueWrites()
            val before = assertNotNull(store.getGame(tableState.id))

            val reply = endRoundForNextRound(tableId = tableState.id, gameRepository = repository, canEndAsExhaustiveDraw = { true })

            assertEquals(message, reply)
            assertSame(before, store.getGame(tableState.id))
        }
    }

    /** 規則現在無法以一般流局結束本局時不登記，例如牌山還有牌的台灣麻將；能結束的日麻照常登記。 */
    @Test
    fun `a rule that cannot end the round as an exhaustive draw yet is refused`() = runTest {
        val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }
        val modules = listOf(
            TaiwanRuleModule(BuiltInRuleModuleIds.TAIWAN, TaiwanRuleConfig()) to "This rule cannot end the round as an exhaustive draw now",
            RiichiRuleModule(BuiltInRuleModuleIds.RIICHI, RiichiRuleConfig()) to "The round ends as an exhaustive draw; the next round follows the settlement",
        )
        modules.forEach { (module, expectedReply) ->
            val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true, startsInitializing = true)
            val initialized = GameInitializer.initialize(
                id = Uuid.random(),
                playerIds = List(4) { Uuid.random() },
                module = module,
                randomness = testRoundRandomness(),
            )
            val game = Game(tableState = initialized.tableState, flowConfig = GameFlowConfig())
            store.initializeVenueWrites { store.load(AuthoritativeStateSnapshot(games = mapOf(game.id to game))) }
            store.openVenueWrites()
            assertTrue(game.tableState.tileWall.remainingCount > 0)

            val reply = endRoundForNextRound(
                tableId = game.id,
                gameRepository = GameRepositoryImpl(store) {},
                canEndAsExhaustiveDraw = moduleRegistry::canEndAsExhaustiveDraw,
            )

            assertEquals(expectedReply, reply)
            val after = assertNotNull(store.getGame(game.id))
            if (module is TaiwanRuleModule) {
                assertSame(game, after)
            } else {
                assertEquals(PendingGameTransition.SettleExhaustiveDraw, after.pendingTransition)
            }
        }
    }

    /** 沒有進行中的對局時不建立任何對局。 */
    @Test
    fun `a missing game is reported`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val tableId = FakeTableStateFactory.create().id

        val reply = endRoundForNextRound(tableId = tableId, gameRepository = componentValidatedGameRepository(store), canEndAsExhaustiveDraw = { true })

        assertEquals("Game not found", reply)
        assertEquals(null, store.getGame(tableId))
    }
}
