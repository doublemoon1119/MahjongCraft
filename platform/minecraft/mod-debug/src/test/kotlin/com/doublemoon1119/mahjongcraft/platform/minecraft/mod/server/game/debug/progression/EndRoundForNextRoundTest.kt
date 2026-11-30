package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證開發指令的流局與換局登記共用提交後錯誤的延後範圍。 */
class EndRoundForNextRoundTest {
    /** 流局的提交通知丟出嚴重錯誤時，仍先登記換局，錯誤之後才往外丟。 */
    @Test
    fun `a fatal commit notification is rethrown after the round transition is registered`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw DrawFatalError()

                override fun onReleased(sequence: Long) = Unit
            },
        )

        assertFailsWith<DrawFatalError> {
            endRoundForNextRound(
                tableId = tableState.id,
                gameRepository = repository,
                declareExhaustiveDraw = { id ->
                    repository.updateGame(
                        gameId = id,
                        history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
                    ) { current -> current!!.copy(tableState = current.tableState.copy(comboCount = current.tableState.comboCount + 1)) to Unit }
                    Outcome.Success(Unit)
                },
            )
        }

        assertEquals(PendingGameTransition.AdvanceRound, store.getGame(tableState.id)?.pendingTransition)
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class DrawFatalError : Error("draw fatal error")
}
