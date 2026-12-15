package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [tryRefreshWaitingParticipant]：只在房間仍相同時執行更新，不修改權威內容。 */
class WaitingParticipantRefreshTest {
    /** 房間相同時執行並回報更新的結果，權威內容不變。 */
    @Test
    fun `refreshes while the room is unchanged`() = runTest {
        val store = AuthoritativeStateStore()
        val room = room()
        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }
        val before = store.snapshot()

        assertTrue(store.tryRefreshWaitingParticipant(room) { true })

        assertEquals(before, store.snapshot())
    }

    /** 房間已不同時不執行更新。 */
    @Test
    fun `skips the refresh when the room changed`() = runTest {
        val store = AuthoritativeStateStore()
        val room = room()
        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }
        var called = false

        val refreshed = store.tryRefreshWaitingParticipant(room.copy(playerIds = room.playerIds + Uuid.random())) {
            called = true
            true
        }

        assertFalse(refreshed)
        assertFalse(called)
    }

    /**
     * 只有房主的等待房間。
     *
     * @return 房間。
     */
    private fun room(): Room {
        val hostId = Uuid.random()
        return Room(id = Uuid.random(), hostId = hostId, gameConfig = GameConfig(FakeMahjongRuleConfig()), playerIds = listOf(hostId))
    }
}
