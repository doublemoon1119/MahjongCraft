package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.server.state.result.openGame
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證各交易鎖釋放後的動作依提交順序執行。 */
class AuthoritativeStateStoreReleasedActionOrderTest {
    /** 前一筆交易的動作還在執行時提交的交易，等前一筆的動作執行完才執行自己的動作。 */
    @Test
    fun `released actions run in commit order`() = runTest {
        val store = AuthoritativeStateStore()
        val game = store.openGame(FakeTableStateFactory.create())
        val order = mutableListOf<String>()

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to game.copy(isMatchOver = true))),
                result = Unit,
                afterReleased = {
                    {
                        // 第二筆交易在第一筆的動作執行中提交，它的動作要排在第一筆之後。
                        launch(start = CoroutineStart.UNDISPATCHED) {
                            store.update { state ->
                                val current = state.games.getValue(game.id)
                                AuthoritativeStateUpdate(
                                    state = state.copy(games = state.games + (game.id to current.copy(isMatchOver = false))),
                                    result = Unit,
                                    afterReleased = { { order += "second" } },
                                )
                            }
                        }
                        order += "first"
                    }
                },
            )
        }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("first", "second"), order)
    }
}
