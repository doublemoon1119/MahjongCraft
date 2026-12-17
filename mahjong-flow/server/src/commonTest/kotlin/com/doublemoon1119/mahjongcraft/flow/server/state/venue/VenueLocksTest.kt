package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [VenueLocks] 的測試。 */
@OptIn(ExperimentalCoroutinesApi::class)
class VenueLocksTest {
    /** 受測的鎖。 */
    private val locks = VenueLocks()

    /** 一個場地被持有時，另一個場地照常取得。 */
    @Test
    fun `holding one venue does not block another venue`() = runTest {
        val held = Uuid.random()
        val release = CompletableDeferred<Unit>()
        val holder = launch { locks.withLock(held) { release.await() } }
        runCurrent()

        val result = withTimeout(1.seconds) { locks.withLock(Uuid.random()) { "other" } }

        assertEquals("other", result)
        release.complete(Unit)
        holder.join()
    }

    /** 同一個場地依序執行；等待者也算使用者，最後一位離開後鎖被移除。 */
    @Test
    fun `the same venue runs one caller at a time and is removed after the last one`() = runTest {
        val venueId = Uuid.random()
        val release = CompletableDeferred<Unit>()
        var secondRan = false
        val first = launch { locks.withLock(venueId) { release.await() } }
        val second = launch { locks.withLock(venueId) { secondRan = true } }
        runCurrent()

        assertFalse(secondRan)
        assertEquals(2, locks.usersOf(venueId))
        release.complete(Unit)
        first.join()
        second.join()

        assertTrue(secondRan)
        assertEquals(0, locks.size)
    }

    /** 取消的等待者離開後，鎖仍是同一把，最後一位離開時移除。 */
    @Test
    fun `a cancelled waiter leaves the lock to the remaining users`() = runTest {
        val venueId = Uuid.random()
        val release = CompletableDeferred<Unit>()
        val first = launch { locks.withLock(venueId) { release.await() } }
        val cancelled = launch { locks.withLock(venueId) { error("A cancelled waiter must not run") } }
        runCurrent()

        cancelled.cancel()
        cancelled.join()

        assertEquals(1, locks.usersOf(venueId))
        release.complete(Unit)
        first.join()
        assertEquals(0, locks.size)
    }
}
