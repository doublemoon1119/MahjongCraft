package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [VenueWriteAccess] 取得場地寫入、證明的持有者綁定、已持有入口與持有中的判斷。 */
@OptIn(ExperimentalCoroutinesApi::class)
class VenueWriteAccessTest {
    /** 受測的入口。 */
    private val access = AuthoritativeStateStore().venueWrites

    /** 場地。 */
    private val venueId = Uuid.random()

    /** 證明只在區塊的協程中、區塊執行期間可用。 */
    @Test
    fun `a proof is usable only by its holder while the block runs`() = runTest {
        lateinit var kept: VenueWriteProof
        access.write(venueId) { proof ->
            kept = proof
            proof.checkUsable(venueId)
            assertFailsWith<IllegalStateException> { proof.checkUsable(Uuid.random()) }
            assertFailsWith<IllegalStateException> { withContext(NonCancellable) { proof.checkUsable(venueId) } }
            val child = coroutineScope { async { runCatching { proof.checkUsable(venueId) } }.await() }
            assertIs<IllegalStateException>(child.exceptionOrNull())
        }

        assertFailsWith<IllegalStateException> { kept.checkUsable(venueId) }
    }

    /** 持有中再取得任何場地都立即失敗，不會等待；交出證明的已持有入口沿用持有，但只限同一個場地。 */
    @Test
    fun `the holder cannot acquire its own venue again but can pass its proof`() = runTest {
        val other = Uuid.random()

        val result = access.write(venueId) { proof ->
            assertFailsWith<IllegalStateException> { access.write(venueId) { } }
            assertFailsWith<IllegalStateException> { access.tryWrite(venueId) { } }
            assertFailsWith<IllegalStateException> { access.write(other, held = proof) { } }
            assertFailsWith<IllegalStateException> { access.write(other) { } }
            assertFailsWith<IllegalStateException> { access.tryWrite(other) { } }
            access.write(venueId, held = proof) { reused -> if (reused === proof) "reused" else "new" }
        }

        assertEquals("reused", result)
    }

    /** 區塊完成後呼叫端才被取消時，照常回傳區塊的結果；區塊沒有完成時照常丟出取消。 */
    @Test
    fun `a completed block keeps its result when the caller is cancelled meanwhile`() = runTest {
        val committed = CompletableDeferred<String?>()
        lateinit var caller: Job
        caller = launch {
            val result = access.write(venueId) {
                caller.cancel()
                null
            }
            committed.complete(result)
        }
        caller.join()

        assertTrue(committed.isCompleted)
        assertNull(committed.getCompleted())

        val unfinished = CompletableDeferred<Unit>()
        val suspended = launch { unfinished.complete(access.write(venueId) { unfinished.await() }) }
        runCurrent()
        suspended.cancel()
        suspended.join()
        assertFalse(unfinished.isCompleted)
    }

    /** 其他執行階段的證明不能用在已持有入口，區塊不執行。 */
    @Test
    fun `a proof of another runtime is refused at the held entry`() = runTest {
        val other = AuthoritativeStateStore().venueWrites
        var ran = false

        other.write(venueId) { foreign ->
            assertFailsWith<IllegalStateException> { access.write(venueId, held = foreign) { ran = true } }
        }

        assertFalse(ran)
    }

    /** 不等待的取得在開放時執行區塊；關閉後兩種取得都不執行區塊。 */
    @Test
    fun `closing stops both kinds of acquisition`() = runTest {
        assertEquals(ImmediateVenueWrite.Acquired(1), access.tryWrite(venueId) { 1 })

        access.close()

        assertEquals(ImmediateVenueWrite.Closed, access.tryWrite(venueId) { error("must not run") })
        assertFailsWith<VenueWriteSequenceClosedException> { access.write(venueId) { error("must not run") } }
    }

    /** 同一場地依登記先後一次一個；不同場地互不等待。 */
    @Test
    fun `writes to one venue run one at a time in registration order`() = runTest {
        val order = mutableListOf<String>()
        val release = CompletableDeferred<Unit>()
        val first = launch {
            access.write(venueId) {
                order += "first"
                release.await()
            }
        }
        runCurrent()
        val second = launch { access.write(venueId) { order += "second" } }
        runCurrent()
        val third = launch { access.write(venueId) { order += "third" } }
        runCurrent()
        access.write(Uuid.random()) { order += "other venue" }

        assertEquals(listOf("first", "other venue"), order)

        release.complete(Unit)
        joinAll(first, second, third)
        assertEquals(listOf("first", "other venue", "second", "third"), order)
        assertEquals(0, access.registeredVenueCount)
    }

    /** 不等待的取得不越過已登記的等待者，包括剛輪到、還沒開始執行的等待者。 */
    @Test
    fun `an immediate write never overtakes a registered writer`() = runTest {
        val release = CompletableDeferred<Unit>()
        val afterRelease = async {
            access.write(venueId) { release.await() }
            // 等待者已經輪到、但還沒恢復執行。
            access.tryWrite(venueId) { error("must not run") }
        }
        runCurrent()
        val waiter = launch { access.write(venueId) { } }
        runCurrent()

        assertEquals(ImmediateVenueWrite.Contended, access.tryWrite(venueId) { error("must not run") })
        release.complete(Unit)
        assertEquals(ImmediateVenueWrite.Contended, afterRelease.await())

        waiter.join()
        assertEquals(ImmediateVenueWrite.Acquired(1), access.tryWrite(venueId) { 1 })
    }

    /**
     * 呼叫端已被取消時，不等待的取得在檢查場地之前就丟出取消：不執行區塊、不留下登記；入口已關閉時也是取消，不回報關閉。
     */
    @Test
    fun `an immediate write of a cancelled caller neither runs nor registers`() = runTest {
        var ran = false
        val outcomes = mutableListOf<Throwable?>()
        val callers = launch(start = CoroutineStart.UNDISPATCHED) {
            currentCoroutineContext().job.cancel()
            outcomes += runCatching { access.tryWrite(venueId) { ran = true } }.exceptionOrNull()
            access.close()
            outcomes += runCatching { access.tryWrite(venueId) { ran = true } }.exceptionOrNull()
        }
        callers.join()

        assertEquals(2, outcomes.size)
        assertTrue(outcomes.all { it is CancellationException }, outcomes.toString())
        assertFalse(ran)
        assertEquals(0, access.registeredVenueCount)
        assertEquals(ImmediateVenueWrite.Closed, access.tryWrite(venueId) { error("must not run") })
    }

    /** 等待中被取消的寫入不執行，後面的等待者照常取得。 */
    @Test
    fun `a writer cancelled while waiting leaves the queue`() = runTest {
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        val holder = launch { access.write(venueId) { release.await() } }
        runCurrent()
        val cancelled = launch { access.write(venueId) { order += "cancelled" } }
        runCurrent()
        val next = launch { access.write(venueId) { order += "next" } }
        runCurrent()

        cancelled.cancel()
        release.complete(Unit)
        joinAll(holder, cancelled, next)

        assertEquals(listOf("next"), order)
        assertEquals(0, access.registeredVenueCount)
    }

    /** 初始化期間只有初始化區塊能取得；其他寫入排隊、不等待的取得被拒，開放後依登記順序執行。 */
    @Test
    fun `only initialization writes run before opening`() = runTest {
        val initializing = AuthoritativeStateStore(startsInitializing = true).venueWrites
        val order = mutableListOf<String>()
        val queued = launch { initializing.write(venueId) { order += "queued" } }
        runCurrent()

        assertEquals(ImmediateVenueWrite.Contended, initializing.tryWrite(venueId) { error("must not run") })
        initializing.initialize {
            initializing.write(venueId) { order += "restore" }
            coroutineScope { launch { initializing.write(venueId) { order += "restore child" } } }
        }
        assertEquals(listOf("restore", "restore child"), order)

        initializing.open()
        queued.join()
        assertEquals(listOf("restore", "restore child", "queued"), order)
        assertFailsWith<IllegalStateException> { initializing.initialize { } }
    }

    /** 關閉時排隊中的寫入失敗，持有中的寫入照常完成；排空要等持有者結束。中止之後不算已關閉並排空。 */
    @Test
    fun `closing rejects queued writers and drains after the holder`() = runTest {
        val release = CompletableDeferred<Unit>()
        var holderFinished = false
        val holder = launch {
            access.write(venueId) {
                release.await()
                holderFinished = true
            }
        }
        runCurrent()
        val queued = async { runCatching { access.write(venueId) { error("must not run") } } }
        runCurrent()

        access.close()

        assertIs<VenueWriteSequenceClosedException>(queued.await().exceptionOrNull())
        assertFalse(access.awaitDrained(1.seconds))
        assertFalse(access.isClosedAndDrained)
        release.complete(Unit)
        holder.join()
        assertTrue(holderFinished)
        assertTrue(access.awaitDrained(1.seconds))
        assertTrue(access.isClosedAndDrained)

        access.abort()
        assertFalse(access.isClosedAndDrained)
    }

    /** 已輪到但還沒開始的寫入被關閉撤銷：排空不等它恢復執行；之後恢復時區塊不執行。 */
    @Test
    fun `closing revokes a writer granted but not yet started`() = runTest {
        val release = CompletableDeferred<Unit>()
        var ran = false
        // 等待者的恢復停在不推進的排程上，模擬調度器還沒執行它。
        val parked = ParkingDispatcher()
        val holder = launch { access.write(venueId) { release.await() } }
        runCurrent()
        val waiter = async(parked) { runCatching { access.write(venueId) { ran = true } } }
        parked.runAll()

        release.complete(Unit)
        holder.join()
        access.close()

        try {
            assertTrue(access.awaitDrained(1.seconds))
            assertTrue(access.isClosedAndDrained)
        } finally {
            parked.runAll()
        }
        assertIs<VenueWriteSequenceClosedException>(waiter.await().exceptionOrNull())
        assertFalse(ran)
    }

    /** 已輪到但還沒開始的寫入被取消時，下一個等待者照常取得。 */
    @Test
    fun `cancelling a granted writer hands the venue to the next one`() = runTest {
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        lateinit var granted: Job
        val holder = launch {
            access.write(venueId) { release.await() }
            granted.cancel()
        }
        runCurrent()
        granted = launch { access.write(venueId) { order += "granted" } }
        runCurrent()
        val next = launch { access.write(venueId) { order += "next" } }
        runCurrent()

        release.complete(Unit)
        joinAll(holder, granted, next)

        assertEquals(listOf("next"), order)
        assertEquals(0, access.registeredVenueCount)
    }

    /** 不等待的取得在保留時就已開始：之後關閉仍讓它跑完，排空等它結束。 */
    @Test
    fun `an immediate write that started before closing is drained`() = runTest {
        val release = CompletableDeferred<Unit>()
        val immediate = async {
            access.tryWrite(venueId) {
                release.await()
                1
            }
        }
        runCurrent()

        access.close()

        assertFalse(access.awaitDrained(1.seconds))
        release.complete(Unit)
        assertEquals(ImmediateVenueWrite.Acquired(1), immediate.await())
        assertTrue(access.awaitDrained(1.seconds))
    }

    /** 持有中的協程與它的子協程都算在持有中；持有結束後不算。 */
    @Test
    fun `an active hold is seen by the holder and its children`() = runTest {
        requireNoHeldVenueWrite()

        access.write(venueId) {
            assertFailsWith<IllegalStateException> { requireNoHeldVenueWrite() }
            coroutineScope { launch { assertFailsWith<IllegalStateException> { requireNoHeldVenueWrite() } } }
        }

        requireNoHeldVenueWrite()
    }

    /** 只在 [runAll] 時執行收到的工作，用來讓協程的恢復停住。 */
    private class ParkingDispatcher : CoroutineDispatcher() {
        /** 等待執行的工作。 */
        private val queued = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queued += block
        }

        /** 執行目前與執行期間新收到的所有工作。 */
        fun runAll() {
            while (queued.isNotEmpty()) queued.removeFirst().run()
        }
    }
}
