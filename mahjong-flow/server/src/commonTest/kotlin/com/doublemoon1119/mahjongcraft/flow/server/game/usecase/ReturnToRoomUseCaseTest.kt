package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.MatchReplacedException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ProgressionChainBrokenException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.repository.FakeRoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.service.FakeRoomEventPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.game.service.RecordingGameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** 驗證正常終局回房的收尾隔離與提交後錯誤的傳遞順序。 */
class ReturnToRoomUseCaseTest {
    /** 第一位玩家的回房通知失敗時，仍回報回房成功，其他玩家照常收到通知。 */
    @Test
    fun `a failed first join keeps the result and still notifies the others`() = runTest {
        var failingPlayer: Uuid? = null
        val joinFailure = IllegalStateException("join failed")
        val fixtures = Fixtures(beforeJoin = { playerId -> if (playerId == failingPlayer) throw joinFailure })
        val game = fixtures.openFinishedGame()
        failingPlayer = game.roomPlayerIds.first()

        val result = fixtures.useCase(game.id)

        assertIs<Outcome.Success<*>>(result)
        assertEquals(
            expected = listOf(RecordingGameFailureDiagnosticsReporter.CleanupFailure(game.id, "room-join", failingPlayer, joinFailure)),
            actual = fixtures.diagnostics.cleanupFailures,
        )
        assertNull(fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
        game.roomPlayerIds.drop(1).forEach { playerId ->
            assertEquals(JoinReason.MatchEnded, fixtures.roomEvents.getJoinReason(game.id, playerId, playerId))
        }
    }

    /** 回房的提交通知丟出嚴重錯誤時，清除與回房通知照常完成，錯誤在收尾後才丟出。 */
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

        assertSame(fixtures.store.getRoom(game.id), fixtures.presentation.getRoomClears(game.id).single())
        game.roomPlayerIds.forEach { playerId ->
            assertEquals(JoinReason.MatchEnded, fixtures.roomEvents.getJoinReason(game.id, playerId, playerId))
        }
    }

    /** 預期場次的範圍內，場地已換成另一場（即使那一場也已結束）時不回房，那一場維持原狀。 */
    @Test
    fun `another match is not returned within an expected match`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openFinishedGame()

        assertFailsWith<MatchReplacedException> { withExpectedMatch(game.id, Uuid.random()) { fixtures.useCase(game.id) } }

        assertEquals(game, fixtures.store.getGame(game.id))
        assertIs<Outcome.Success<*>>(withExpectedMatch(game.id, game.matchId) { fixtures.useCase(game.id) })
        assertNull(fixtures.store.getGame(game.id))
    }

    /** 推進鏈之外有寫入之後，鏈內的回房在交易內被拒，那一場維持原狀；鏈尾仍是目前版本時照常回房。 */
    @Test
    fun `a return through a chain follows the chain tip`() = runTest {
        val fixtures = Fixtures()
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

    /** 只轉移排定回房的對局時，對局沒有掛著回房的待完成流程就視為對局已不是讀到的局面，不回房。 */
    @Test
    fun `pending only returns a game that is scheduled to return`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openFinishedGame()

        assertEquals(Outcome.Error(GameError.GameNotFound(game.id)), fixtures.useCase(game.id, pendingOnly = true))
        assertEquals(game, fixtures.store.getGame(game.id))

        val scheduled = game.copy(pendingTransition = PendingGameTransition.ReturnToRoom)
        fixtures.store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to scheduled)), Unit) }
        assertIs<Outcome.Success<*>>(fixtures.useCase(game.id, pendingOnly = true))
        assertNull(fixtures.store.getGame(game.id))
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class ReturnFatalError : Error("return fatal error")

    /**
     * 測試用的回房依賴，使用正式權威儲存。
     *
     * @param beforeJoin 通知某位玩家回房前執行，可模擬通知失敗。
     */
    private class Fixtures(beforeJoin: suspend (Uuid) -> Unit = {}) {
        val store = AuthoritativeStateStore()
        val roomEvents = FakeRoomEventPublisher()
        val presentation = FakeGamePresentationPublisher()
        val diagnostics = RecordingGameFailureDiagnosticsReporter()
        val useCase = ReturnToRoomUseCase(
            authoritativeStateStore = store,
            roomSnapshotRepository = FakeRoomSnapshotRepository(),
            eventPublisher = HookedRoomEvents(roomEvents, beforeJoin),
            presentationPublisher = presentation,
            diagnostics = diagnostics,
            failurePolicy = ExtensionFailurePolicy.Default,
        )

        /** 建立一場已結束、等待回房的對局。 */
        suspend fun openFinishedGame(): Game {
            val game = Game(
                tableState = FakeTableStateFactory.create(id = Uuid.random(), config = RiichiRuleConfig()),
                flowConfig = GameFlowConfig(),
                isMatchOver = true,
            )
            return store.update { state ->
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
