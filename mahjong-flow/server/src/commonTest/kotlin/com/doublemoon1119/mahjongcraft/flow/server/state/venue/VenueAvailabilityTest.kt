package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [AuthoritativeStateStore.setVenueAvailability]：不可用的場地拒絕一般寫入，標明的操作照常寫入。 */
class VenueAvailabilityTest {
    /** 改變不可用場地的一般交易被拒，狀態不變。 */
    @Test
    fun `a write to an unavailable venue is rejected without changes`() = runTest {
        val store = AuthoritativeStateStore()
        val venueId = Uuid.random()
        store.setVenueAvailability { id -> id != venueId }

        val failure = assertFailsWith<VenueUnavailableException> {
            store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (venueId to room(venueId))), Unit) }
        }

        assertEquals(venueId, failure.venueId)
        assertNull(store.snapshot().rooms[venueId])
    }

    /** 標明可在不可用時寫入的交易照常採用。 */
    @Test
    fun `an operation allowed while unavailable is adopted`() = runTest {
        val store = AuthoritativeStateStore()
        val venueId = Uuid.random()
        store.setVenueAvailability { false }

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(rooms = state.rooms + (venueId to room(venueId))),
                result = Unit,
                unavailableVenueWrite = UnavailableVenueWrite.CLEANUP,
            )
        }

        assertEquals(venueId, store.snapshot().rooms[venueId]?.id)
    }

    /** 只改變其他場地的交易不受不可用場地影響；換回一律可用後不再拒絕。 */
    @Test
    fun `other venues and the default source are not affected`() = runTest {
        val store = AuthoritativeStateStore()
        val missing = Uuid.random()
        val other = Uuid.random()
        store.setVenueAvailability { id -> id != missing }

        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (other to room(other))), Unit) }
        store.setVenueAvailability(VenueAvailability.ALWAYS)
        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (missing to room(missing))), Unit) }

        assertEquals(setOf(other, missing), store.snapshot().rooms.keys)
    }

    /**
     * 建立一個只有主持人的房間。
     *
     * @param venueId 場地識別碼。
     * @return 房間。
     */
    private fun room(venueId: Uuid): Room {
        val hostId = Uuid.random()
        return Room(id = venueId, hostId = hostId, gameConfig = GameConfig(FakeMahjongRuleConfig()), playerIds = listOf(hostId))
    }

    /** 在標明的範圍內，沒有自己標明的交易照常寫入；範圍外仍被拒。 */
    @Test
    fun `writes inside an allowing scope are adopted`() = runTest {
        val store = AuthoritativeStateStore()
        val venueId = Uuid.random()
        store.setVenueAvailability { false }

        allowingUnavailableVenue(UnavailableVenueWrite.OFFLINE_PAUSE) {
            store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (venueId to room(venueId))), Unit) }
        }
        assertFailsWith<VenueUnavailableException> {
            store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms - venueId), Unit) }
        }

        assertEquals(venueId, store.snapshot().rooms[venueId]?.id)
    }

    /** 不等待地持有寫入：沒有人持有時執行並回傳結果；正被持有時不執行，回傳 null。 */
    @Test
    fun `an immediate hold runs only when the venue is free`() = runTest {
        val store = AuthoritativeStateStore()
        val venueId = Uuid.random()

        assertEquals(1, store.tryWriteVenue(venueId) { 1 })
        store.writeVenue(venueId) {
            val other = backgroundScope.async { store.tryWriteVenue(venueId) { error("must not run") } }
            assertNull(other.await())
        }
    }

    /** 不帶證明的不等待持有與 [AuthoritativeStateStore.tryWriteVenue] 一樣：沒有人持有時執行，正被持有時不執行。 */
    @Test
    fun `a hold without a proof runs only when the venue is free`() = runTest {
        val store = AuthoritativeStateStore()
        val venueId = Uuid.random()

        assertEquals(1, store.tryHoldVenue(venueId) { 1 })
        store.writeVenue(venueId) {
            val other = backgroundScope.async { store.tryHoldVenue(venueId) { error("must not run") } }
            assertNull(other.await())
        }
    }
}
