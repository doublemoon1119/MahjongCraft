package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.GameEventExclusions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics.MatchStatisticsService
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.createTestAppCoroutineScope
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** 驗證 debug 指令共用牌桌範圍對場次紀錄的排除。 */
class DebugPlayerTableScopeTest {
    /** 用過 debug 指令的場次停止歷史紀錄，之後的事實不再追加。 */
    @Test
    fun `excluding the current match stops its history recording`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val tableState = FakeTableStateFactory.create()
        val game = Game(tableState, GameFlowConfig())
        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to game)),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    pair = game.id to listOf(HistoryEventDraft(null, HistoryFact.MatchStarted(tableState, game.flowConfig, emptyMap()))),
                ),
            )
        }
        val playerTableScope = DebugPlayerTableScope(
            authority = testServerSessionAuthority(store, PlayerMembershipRepositoryImpl()),
            exclusions = GameEventExclusions(),
            statistics = MatchStatisticsService(
                moduleRegistry = MahjongModuleRegistryImpl(),
                componentRegistry = ComponentRegistryImpl(),
                componentViews = emptyPersistenceRegistries().componentViews,
                evaluator = PlayerStatisticsItemEvaluator(PlayerStatisticsItemRegistry()),
                isExcluded = { false },
                dispatchers = TestCoroutineDispatchers(),
            ),
            scope = createTestAppCoroutineScope(TestCoroutineDispatchers()),
            dispatchers = TestCoroutineDispatchers(),
            gameplayAdmission = GameplayAdmission.ALWAYS,
        )

        playerTableScope.excludeCurrentMatch(game.id)

        val recording = store.snapshot().historyRecordingState
        assertEquals(HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED, recording.decisionsByMatchId[game.matchId])
        assertEquals(listOf(1L), recording.pendingEvents.map { it.sequence })
        assertEquals(2L, recording.firstMissingSequenceByMatchId[game.matchId])
    }

    /** 世界暫停時改變對局的指令動作不寫入，回覆世界暫停中；准許時照常寫入並回覆動作的結果。 */
    @Test
    fun `a gameplay command changes nothing while the world is paused`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val game = Game(FakeTableStateFactory.create(), GameFlowConfig())
        repository.updateGame(game.id) { game to Unit }
        var open = false
        val admission = object : GameplayAdmission {
            override fun isOpen() = open

            override suspend fun awaitOpen() = error("A command does not wait")
        }
        val action: suspend () -> String = {
            repository.updateGame(game.id) { current -> current?.copy(offlinePauseElapsed = 1.seconds) to Unit }
            "changed"
        }

        assertEquals(DebugPlayerTableScope.WORLD_PAUSED_REPLY, gameplayReply(admission, action))
        assertEquals(Duration.ZERO, repository.getGame(game.id)?.offlinePauseElapsed)
        open = true
        assertEquals("changed", gameplayReply(admission, action))
        assertEquals(1.seconds, repository.getGame(game.id)?.offlinePauseElapsed)
    }

    /** 世界暫停時改變對局的指令在排除場次之前停下：動作不執行，場次照常紀錄；准許時排除場次並執行動作。 */
    @Test
    fun `a gameplay command keeps the match recorded while the world is paused`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val tableState = FakeTableStateFactory.create()
        val game = Game(tableState, GameFlowConfig())
        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to game)),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    pair = game.id to listOf(HistoryEventDraft(null, HistoryFact.MatchStarted(tableState, game.flowConfig, emptyMap()))),
                ),
            )
        }
        var open = false
        val playerTableScope = DebugPlayerTableScope(
            authority = testServerSessionAuthority(store, PlayerMembershipRepositoryImpl()),
            exclusions = GameEventExclusions(),
            statistics = MatchStatisticsService(
                moduleRegistry = MahjongModuleRegistryImpl(),
                componentRegistry = ComponentRegistryImpl(),
                componentViews = emptyPersistenceRegistries().componentViews,
                evaluator = PlayerStatisticsItemEvaluator(PlayerStatisticsItemRegistry()),
                isExcluded = { false },
                dispatchers = TestCoroutineDispatchers(),
            ),
            scope = createTestAppCoroutineScope(TestCoroutineDispatchers()),
            dispatchers = TestCoroutineDispatchers(),
            gameplayAdmission = object : GameplayAdmission {
                override fun isOpen() = open

                override suspend fun awaitOpen() = error("A command does not wait")
            },
        )
        var runs = 0
        val recording = store.snapshot().historyRecordingState

        val paused = playerTableScope.gameplayCommandReply(game.id) { "ran ${++runs}" }

        assertEquals(DebugPlayerTableScope.WORLD_PAUSED_REPLY, paused)
        assertEquals(0, runs)
        assertEquals(recording, store.snapshot().historyRecordingState)
        open = true
        assertEquals("ran 1", playerTableScope.gameplayCommandReply(game.id) { "ran ${++runs}" })
        assertEquals(HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED, store.snapshot().historyRecordingState.decisionsByMatchId[game.matchId])
    }
}
