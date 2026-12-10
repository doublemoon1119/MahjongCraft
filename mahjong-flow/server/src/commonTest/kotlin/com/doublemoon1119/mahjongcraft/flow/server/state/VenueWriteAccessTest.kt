package com.doublemoon1119.mahjongcraft.flow.server.state

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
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

    /** 持有中再取得同一個場地立即失敗；其他場地照常取得。交出證明的已持有入口沿用持有。 */
    @Test
    fun `the holder cannot acquire its own venue again but can pass its proof`() = runTest {
        val other = Uuid.random()

        val result = access.write(venueId) { proof ->
            assertFailsWith<IllegalStateException> { access.write(venueId) { } }
            assertFailsWith<IllegalStateException> { access.tryWrite(venueId) { } }
            assertFailsWith<IllegalStateException> { access.write(other, held = proof) { } }
            access.write(other) { }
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
}
