package com.doublemoon1119.mahjongcraft.flow.server.game.start

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.MatchReplacedException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.PresentationBusyDeferredException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ProgressionChainBrokenException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.whenPresentationIdle
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.updateVenue
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.game.abort.RecordingGameFailureDiagnosticsReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** 驗證正常終局回房的收尾隔離與提交後錯誤的傳遞順序。 */
class ReturnToRoomUseCaseTest {
    /** 清桌失敗時仍回報回房成功，只回報這一步，房間照常寫入。 */
    @Test
    fun `a failed table clear keeps the result`() = runTest {
        val clearFailure = IllegalStateException("clear failed")
        val fixtures = Fixtures(clearFailure = clearFailure)
        val game = fixtures.openFinishedGame()

        val result = fixtures.useCase(game.id)

        assertIs<Outcome.Success<*>>(result)
        assertEquals(
            expected = listOf(RecordingGameFailureDiagnosticsReporter.CleanupFailure(game.id, "clear-removed-match", null, clearFailure)),
            actual = fixtures.diagnostics.cleanupFailures,
        )
        assertNotNull(fixtures.store.getRoom(game.id))
        assertNull(fixtures.store.getGame(game.id))
    }

    /** 清桌丟出取消而呼叫端沒有被取消時，與一般失敗一樣只回報這一步，回房照常成功。 */
    @Test
    fun `a cancelled table clear is reported as that step`() = runTest {
        val clearCancellation = CancellationException("clear cancelled")
        val fixtures = Fixtures(clearFailure = clearCancellation)
        val game = fixtures.openFinishedGame()

        assertIs<Outcome.Success<*>>(fixtures.useCase(game.id))

        assertEquals(
            expected = listOf(RecordingGameFailureDiagnosticsReporter.CleanupFailure(game.id, "clear-removed-match", null, clearCancellation)),
            actual = fixtures.diagnostics.cleanupFailures,
        )
        assertNotNull(fixtures.store.getRoom(game.id))
    }

    /** 清桌丟出嚴重錯誤時，回房已提交，錯誤在收尾結束後丟出，不回報為可隔離的失敗。 */
    @Test
    fun `a fatal table clear is thrown after the return is committed`() = runTest {
        val clearFatal = ReturnFatalError()
        val fixtures = Fixtures(clearFailure = clearFatal)
        val game = fixtures.openFinishedGame()

        assertSame(clearFatal, assertFailsWith<ReturnFatalError> { fixtures.useCase(game.id) })

        assertEquals(emptyList(), fixtures.diagnostics.cleanupFailures)
        assertNotNull(fixtures.store.getRoom(game.id))
        assertNull(fixtures.store.getGame(game.id))
    }

    /** 回房的提交通知丟出嚴重錯誤時，清桌照常完成，錯誤在收尾後才丟出。 */
    @Test
    fun `a fatal commit notification is rethrown after the room is published`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openFinishedGame()
        fixtures.store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw ReturnFatalError()

                override fun onReleased(sequence: Long) = Unit
            },
        )

        assertFailsWith<ReturnFatalError> { fixtures.useCase(game.id) }

        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
    }

    /** 回房在交易採用時恰好交出一次被移除的場次；之後房間被修改或已開新場都不再交出。 */
    @Test
    fun `the removed match is handed over once when the return is adopted`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openFinishedGame()
        assertIs<Outcome.Success<*>>(fixtures.useCase(game.id))
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
        fixtures.store.updateVenue(game.id) { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms.mapValues { it.value.copy(hostId = Uuid.random()) }), Unit) }
        val next = game.copy(matchId = Uuid.random(), isMatchOver = false)
        fixtures.store.updateVenue(game.id) { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms - game.id, games = state.games + (game.id to next)), Unit) }

        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
        assertEquals(next, fixtures.store.getGame(game.id))
    }

    /** 預期場次的範圍內，場地已換成另一場（即使那一場也已結束）時不回房，那一場維持原狀。 */
    @Test
    fun `another match is not returned within an expected match`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openFinishedGame()

        assertFailsWith<MatchReplacedException> { withExpectedMatch(game.id, Uuid.random(), fixtures.store.getGameVersioned(game.id).version.loadGeneration) { fixtures.useCase(game.id) } }

        assertEquals(game, fixtures.store.getGame(game.id))
        assertIs<Outcome.Success<*>>(withExpectedMatch(game.id, game.matchId, fixtures.store.getGameVersioned(game.id).version.loadGeneration) { fixtures.useCase(game.id) })
        assertNull(fixtures.store.getGame(game.id))
    }

    /** 推進鏈之外有寫入之後，鏈內的回房在交易內被拒，那一場維持原狀；鏈尾仍是目前版本時照常回房。 */
    @Test
    fun `a return through a chain follows the chain tip`() = runTest {
        val fixtures = Fixtures(reloadable = true)
        val game = fixtures.openFinishedGame()

        withProgressionChain(fixtures.store.getGameVersioned(game.id), game.matchId) {
            fixtures.store.load(fixtures.store.snapshot())
            assertFailsWith<ProgressionChainBrokenException> { fixtures.useCase(game.id) }
        }
        val reloaded = fixtures.store.getGameVersioned(game.id)
        assertEquals(game, reloaded.game)

        withProgressionChain(reloaded, game.matchId) { assertIs<Outcome.Success<*>>(fixtures.useCase(game.id)) }
        assertNull(fixtures.store.getGame(game.id))
    }

    /** 推進對局的閒置守門在回房的交易內以讀到的對局核對：呈現忙碌時延後、對局原樣保留，閒置時照常回房。 */
    @Test
    fun `the return waits for the presentation inside its transaction`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openFinishedGame()
        fixtures.store.updateVenue(game.id) { state ->
            AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game.copy(pendingTransition = PendingGameTransition.ReturnToRoom))), Unit)
        }
        val scheduled = checkNotNull(fixtures.store.getGame(game.id))
        val checked = mutableListOf<Game>()

        assertFailsWith<PresentationBusyDeferredException> {
            whenPresentationIdle(venueId = game.id, isBusy = { current, _ ->
                checked += current
                true
            }) { fixtures.useCase(game.id, pendingOnly = true) }
        }

        assertEquals(listOf(scheduled), checked)
        assertEquals(scheduled, fixtures.store.getGame(game.id))
        assertIs<Outcome.Success<*>>(whenPresentationIdle(game.id, isBusy = { _, _ -> false }) { fixtures.useCase(game.id, pendingOnly = true) })
        assertNull(fixtures.store.getGame(game.id))
    }

    /** 只轉移排定回房的對局時，對局沒有掛著回房的待完成流程就視為對局已不是讀到的局面，不回房。 */
    @Test
    fun `pending only returns a game that is scheduled to return`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openFinishedGame()

        assertEquals(Outcome.Error(GameError.GameNotFound(game.id)), fixtures.useCase(game.id, pendingOnly = true))
        assertEquals(game, fixtures.store.getGame(game.id))

        val scheduled = game.copy(pendingTransition = PendingGameTransition.ReturnToRoom)
        fixtures.store.updateVenue(game.id) { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to scheduled)), Unit) }
        assertIs<Outcome.Success<*>>(fixtures.useCase(game.id, pendingOnly = true))
        assertNull(fixtures.store.getGame(game.id))
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class ReturnFatalError : Error("return fatal error")

    /**
     * 測試用的回房依賴，使用正式權威儲存。
     *
     * @param clearFailure 清桌時丟出的失敗。null 時照常清桌。
     * @param reloadable 是否允許測試在對局中途重新載入權威狀態。正式執行階段只在開檔時載入，所以可重新載入的 store 不要求寫入證明。
     */
    private class Fixtures(clearFailure: Throwable? = null, reloadable: Boolean = false) {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = !reloadable)
        val presentation = FakeGamePresentationPublisher()
        val diagnostics = RecordingGameFailureDiagnosticsReporter()
        val useCase = ReturnToRoomUseCase(
            authoritativeStateStore = store,
            presentationPublisher = FailingClearPresentation(presentation, clearFailure),
            diagnostics = diagnostics,
            failurePolicy = ExtensionFailurePolicy.Default,
        )

        /** 建立一場已結束、等待回房的對局。 */
        suspend fun openFinishedGame(): Game {
            val game = Game(
                tableState = FakeRiichiTableStateFactory.create(id = Uuid.random(), config = RiichiRuleConfig()),
                flowConfig = GameFlowConfig(),
                isMatchOver = true,
            )
            return store.updateVenue(game.id) { state ->
                AuthoritativeStateUpdate(
                    state = state.copy(games = state.games + (game.id to game)),
                    result = game,
                    historyDraftsByVenueId = mapOf(
                        pair = game.id to listOf(
                            element = HistoryEventDraft(
                                actorPlayerId = null,
                                fact = HistoryFact.MatchStarted(game.tableState, game.flowConfig, game.aiPlayerStrategyKeys),
                            ),
                        ),
                    ),
                )
            }
        }
    }
}

/**
 * 清桌時丟出 [failure]，其餘照 [delegate] 處理。
 *
 * @property delegate 實際記錄呈現的出口。
 * @property failure 清桌時丟出的失敗。null 時照 [delegate] 清桌。
 */
internal class FailingClearPresentation(
    private val delegate: GamePresentationPublisher,
    private val failure: Throwable?,
) : GamePresentationPublisher by delegate {
    override fun clearRemovedMatch(venueId: Uuid, matchId: Uuid) {
        failure?.let { throw it }
        delegate.clearRemovedMatch(venueId, matchId)
    }
}
