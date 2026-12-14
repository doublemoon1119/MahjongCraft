package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 驗證開局與成功後的推進登記共用提交後錯誤的延後範圍。 */
class StartThenRequestAdvanceTest {
    /** 開局的提交通知丟出嚴重錯誤時，仍先登記推進，錯誤之後才往外丟。 */
    @Test
    fun `a fatal commit notification is rethrown after the advance request`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw StartFatalError()

                override fun onReleased(sequence: Long) = Unit
            },
        )
        val requested = mutableListOf<Uuid>()

        assertFailsWith<StartFatalError> {
            startThenRequestAdvance(
                start = {
                    repository.updateGame(
                        gameId = tableState.id,
                        history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
                    ) { current -> current!!.copy(isMatchOver = true) to Unit }
                    Outcome.Success(tableState.id)
                },
                requestAdvance = { requested += it },
                reportFailure = { error("A committed start must not be reported as a failure") },
                reportHeld = { error("A committed start was not held") },
            )
        }

        assertEquals(listOf(tableState.id), requested)
    }

    /** 開局失敗時回覆開局者，不登記推進。 */
    @Test
    fun `a failed start is reported without an advance request`() = runTest {
        val roomId = Uuid.random()
        val reported = mutableListOf<RoomError>()

        startThenRequestAdvance(
            start = { Outcome.Error(RoomError.RoomNotFound(roomId)) },
            requestAdvance = { error("A failed start must not request an advance") },
            reportFailure = { reported += it },
            reportHeld = { error("A failed start was not held") },
        )

        assertEquals(listOf<RoomError>(RoomError.RoomNotFound(roomId)), reported)
    }

    /** 開局因不准許遊戲推進而沒有提交時回覆開局者，不登記推進，也不當成失敗。 */
    @Test
    fun `a held start is reported without an advance request`() = runTest {
        var held = 0

        startThenRequestAdvance(
            start = { null },
            requestAdvance = { error("A held start must not request an advance") },
            reportFailure = { error("A held start is not a failure") },
            reportHeld = { held++ },
        )

        assertEquals(1, held)
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class StartFatalError : Error("start fatal error")
}
