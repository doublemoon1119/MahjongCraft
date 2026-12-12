package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.MainThreadDrain
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.ManualTimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** [TablePresentationQueue] 的加入、抽取、結算、退休與處置測試。測試執行緒就是擷取的伺服器執行緒。 */
class TablePresentationQueueTest {
    /** 項目依加入順序開始；在伺服器執行緒加入也不在呼叫中執行。 */
    @Test
    fun `entries start in submission order and never inline`() {
        val fixture = Fixture()
        val order = mutableListOf<String>()

        listOf("wall", "dice", "deal").forEach { name -> fixture.submit(name) { order += name } }

        assertEquals(emptyList(), order)
        fixture.server.runPosted()
        assertEquals(listOf("wall", "dice", "deal"), order)
    }

    /** 關閉之後加入被拒絕，準備函式不執行。 */
    @Test
    fun `submissions after close are rejected without preparing`() {
        val fixture = Fixture()
        fixture.queue.close()
        var prepared = false

        val accepted = fixture.queue.submit("late") {
            prepared = true
            PresentationAdmission(body = {})
        }

        assertFalse(accepted)
        assertFalse(prepared)
    }

    /** 開始 session 之前沒有開放收件；開始之後，即使關閉或處置也記得曾經開放過。 */
    @Test
    fun `the admission history stays opened after close and dispose`() {
        val unstarted = Fixture(start = false)
        assertFalse(unstarted.queue.hasOpened())
        unstarted.queue.dispose(clearSession = false)
        assertFalse(unstarted.queue.hasOpened())

        val fixture = Fixture(start = false)
        fixture.queue.startSession(fixture.server)
        assertTrue(fixture.queue.hasOpened())
        fixture.queue.close()
        assertTrue(fixture.queue.hasOpened())
        fixture.queue.dispose(clearSession = false)
        assertTrue(fixture.queue.hasOpened())
    }

    /** 發布失敗時撤銷準備，項目不排隊也不結算。 */
    @Test
    fun `a failing publish rolls back the preparation and never settles`() {
        val fixture = Fixture()
        var undone = false
        var settled = false
        var ran = false

        val accepted = fixture.queue.submit("broken") { preparation ->
            preparation.onRollback("mark") { undone = true }
            PresentationAdmission(
                body = { ran = true },
                settlement = listOf(PresentationSettlementAction("settle", worldAffine = false) { settled = true }),
                publish = { error("publish failed") },
            )
        }
        fixture.server.runPosted()

        assertFalse(accepted)
        assertTrue(undone)
        assertFalse(ran)
        assertFalse(settled)
    }

    /**
     * 準備交易的撤銷：
     *
     * - 準備函式丟出例外或回傳 null 時，依登記的相反順序撤銷；
     * - 項目被接受時不撤銷。
     */
    @Test
    fun `a preparation rolls back what it acquired unless the entry is accepted`() {
        val fixture = Fixture()
        val events = mutableListOf<String>()

        val thrown = fixture.queue.submit("throws") { preparation ->
            preparation.onRollback("first") { events += "throws: first" }
            preparation.onRollback("second") { events += "throws: second" }
            error("validation failed after acquiring")
        }
        val refused = fixture.queue.submit("refused") { preparation ->
            preparation.onRollback("mark") { events += "refused: mark" }
            null
        }
        val accepted = fixture.queue.submit("accepted") { preparation ->
            preparation.onRollback("mark") { events += "accepted: mark" }
            PresentationAdmission(body = {})
        }

        assertFalse(thrown)
        assertFalse(refused)
        assertTrue(accepted)
        assertEquals(listOf("throws: second", "throws: first", "refused: mark"), events)
    }

    /** 每個被接受的項目恰好結算一次；一個結算動作失敗不影響其他動作。 */
    @Test
    fun `each accepted entry settles exactly once and isolates action failures`() {
        val fixture = Fixture()
        val settled = mutableListOf<String>()

        fixture.queue.submit("deal") {
            PresentationAdmission(
                body = {},
                settlement = listOf(
                    PresentationSettlementAction("fails", worldAffine = true) { error("boom") },
                    PresentationSettlementAction("lease", worldAffine = false) { settled += "lease" },
                ),
            )
        }
        repeat(3) { fixture.server.runPosted() }
        fixture.queue.onTickEnd { true }

        assertEquals(listOf("lease"), settled)
    }

    /** 本體關閉佇列時，還在排隊的項目不執行本體，恰好結算一次。 */
    @Test
    fun `entries still queued when the queue closes settle without running`() {
        val fixture = Fixture()
        val events = mutableListOf<String>()
        fixture.submit("closer") { fixture.queue.close() }
        fixture.queue.submit("queued") {
            PresentationAdmission(
                body = { events += "ran" },
                settlement = listOf(PresentationSettlementAction("settle", worldAffine = false) { events += "settled" }),
            )
        }

        repeat(3) { fixture.server.runPosted() }

        assertEquals(listOf("settled"), events)
    }

    /** 沒有喚醒時，只靠完成回呼排入的結算仍由 tick 結束的備援抽取執行。 */
    @Test
    fun `the tick-end drain runs settlements left without a wake`() {
        val fixture = Fixture()
        val release = CompletableDeferred<Unit>()
        var settled = false
        fixture.queue.submit("waits") {
            PresentationAdmission(
                body = { release.await() },
                settlement = listOf(PresentationSettlementAction("settle", worldAffine = false) { settled = true }),
            )
        }
        fixture.server.runPosted()

        release.complete(Unit)
        fixture.server.dropPosted()
        fixture.queue.onTickEnd { true }

        assertTrue(settled)
    }

    /** 擁有喚醒的貼出失敗時（[Exception] 或 [Error]）走致命錯誤路徑；排隊中的項目照常結算，之後退休。 */
    @Test
    fun `a failed wake that owns its generation closes the queue and retires`() {
        listOf(IllegalStateException("post failed"), OutOfMemoryError("simulated")).forEach { failure ->
            val fixture = Fixture()
            fixture.server.postFailure = failure
            var settled = false

            val first = fixture.queue.submit("first") {
                PresentationAdmission(body = {}, settlement = listOf(PresentationSettlementAction("settle", worldAffine = false) { settled = true }))
            }
            val second = fixture.submit("second") {}
            fixture.queue.onTickEnd { true }

            assertTrue(first, "$failure")
            assertFalse(second, "$failure")
            assertTrue(settled, "$failure")
            assertEquals(listOf("teardown"), fixture.state.events, "$failure")
        }
    }

    /** 本體丟出的一般例外只記錄，項目照常結算，佇列照常運作。 */
    @Test
    fun `an ordinary body failure settles the entry and keeps the queue open`() {
        val fixture = Fixture()
        var settled = false
        fixture.queue.submit("fails") {
            PresentationAdmission(
                body = { error("presentation failed") },
                settlement = listOf(PresentationSettlementAction("settle", worldAffine = false) { settled = true }),
            )
        }

        repeat(2) { fixture.server.runPosted() }
        val later = fixture.submit("later") {}

        assertTrue(settled)
        assertTrue(later)
        fixture.queue.onTickEnd { true }
        assertEquals(emptyList(), fixture.state.events, "An ordinary body failure is not fatal")
    }

    /** 致命錯誤後關閉佇列、回報失敗，閒置後在伺服器執行緒退休、拆除並授予重擺修復。 */
    @Test
    fun `a fatal failure closes, reports and retires once idle`() {
        val fixture = Fixture()
        fixture.state.debt = 1
        fixture.submit("fatal") { throw OutOfMemoryError("simulated") }

        fixture.server.runPosted()
        assertFalse(fixture.submit("after") {})

        fixture.queue.onTickEnd { true }

        assertEquals(listOf("teardown"), fixture.state.events.filter { it == "teardown" })
        assertEquals(0, fixture.state.debt, "The tick-end repair runs once the queue retired after a fatal failure")
        assertEquals(listOf(fixture.server), fixture.state.repairedWorlds, "The repair receives the server the session captured")
    }

    /** 致命錯誤後仍有已認領的工作時，期限到了才退休。 */
    @Test
    fun `a fatal retirement waits for the deadline while work is claimed`() {
        val fixture = Fixture()
        val never = CompletableDeferred<Unit>()
        var settled = false
        fixture.queue.submit("stuck") {
            PresentationAdmission(
                body = { withContext(NonCancellable) { never.await() } },
                settlement = listOf(PresentationSettlementAction("settle", worldAffine = true) { settled = true }),
            )
        }
        fixture.submit("fatal") { throw OutOfMemoryError("simulated") }
        fixture.server.runPosted()

        fixture.queue.onTickEnd { true }
        assertFalse(settled, "Claimed work keeps the fatal retirement waiting until the deadline")
        fixture.clock.advance(TablePresentationQueue.FATAL_SETTLE_TIMEOUT)

        assertTrue(settled)
        assertTrue("teardown" in fixture.state.events)
    }

    /** 不准許開始時項目留在佇列，也不重新貼出喚醒；准許之後的 tick 結束依序開始。 */
    @Test
    fun `entries wait while starting is not admitted`() {
        val fixture = Fixture()
        val order = mutableListOf<String>()
        fixture.admitted = false

        listOf("wall", "dice").forEach { name -> fixture.submit(name) { order += name } }
        assertEquals(1, fixture.server.postedCount)
        fixture.server.runPosted()
        assertEquals(0, fixture.server.postedCount)
        fixture.queue.onTickEnd { true }
        assertEquals(0, fixture.server.postedCount)

        assertEquals(emptyList(), order)
        assertFalse(fixture.queue.hasReadyStopWork())
        fixture.admitted = true
        assertTrue(fixture.queue.hasReadyStopWork())
        fixture.queue.onTickEnd { true }
        assertEquals(listOf("wall", "dice"), order)
    }

    /** 不准許開始新項目時，已開始項目的結算照常執行。 */
    @Test
    fun `settlements run while starting is not admitted`() {
        val fixture = Fixture()
        val release = CompletableDeferred<Unit>()
        var settled = false
        fixture.queue.submit("running") {
            PresentationAdmission(
                body = { release.await() },
                settlement = listOf(PresentationSettlementAction("settle", worldAffine = true) { settled = true }),
            )
        }
        fixture.server.runPosted()
        assertFalse(settled)
        fixture.admitted = false

        release.complete(Unit)
        fixture.queue.onTickEnd { true }

        assertTrue(settled)
    }

    /** 致命退休的期限依期限排程前進；演出的遊戲時間不動、也不准許開始新項目時同樣到期。 */
    @Test
    fun `the fatal deadline follows the watchdog scheduler`() {
        val fixture = Fixture(separateWatchdog = true)
        val never = CompletableDeferred<Unit>()
        var settled = false
        fixture.queue.submit("stuck") {
            PresentationAdmission(
                body = { withContext(NonCancellable) { never.await() } },
                settlement = listOf(PresentationSettlementAction("settle", worldAffine = true) { settled = true }),
            )
        }
        fixture.submit("fatal") { throw OutOfMemoryError("simulated") }
        fixture.server.runPosted()
        fixture.admitted = false
        fixture.queue.onTickEnd { true }

        fixture.clock.advance(TablePresentationQueue.FATAL_SETTLE_TIMEOUT)
        assertFalse(settled)
        fixture.watchdog.advance(TablePresentationQueue.FATAL_SETTLE_TIMEOUT)

        assertTrue(settled)
    }

    /** 停機的閒置等待不等不准許開始的排隊項目；關閉時它們不執行本體，直接結算。 */
    @Test
    fun `stop does not wait for entries that may not start`() {
        val fixture = Fixture()
        var ran = false
        var settled = false
        fixture.admitted = false
        fixture.queue.submit("held") {
            PresentationAdmission(
                body = { ran = true },
                settlement = listOf(PresentationSettlementAction("settle", worldAffine = true) { settled = true }),
            )
        }
        fixture.server.runPosted()

        val idle = CoroutineScope(Dispatchers.Unconfined).launch { fixture.queue.awaitIdle() }
        assertTrue(idle.isCompleted)
        fixture.queue.close()
        fixture.server.runPosted()
        fixture.queue.onTickEnd { true }

        assertFalse(ran)
        assertTrue(settled)
    }

    /** 正常處置在伺服器執行緒結算排隊中的項目並清除呈現狀態，之後效果區段不再執行。 */
    @Test
    fun `disposal settles pending entries, clears the session and stops effects`() {
        val fixture = Fixture()
        val settled = mutableListOf<String>()
        fixture.queue.submit("queued") {
            PresentationAdmission(
                body = {},
                settlement = listOf(
                    PresentationSettlementAction("world", worldAffine = true) { settled += "world" },
                    PresentationSettlementAction("lease", worldAffine = false) { settled += "lease" },
                ),
            )
        }

        fixture.queue.dispose(clearSession = true)
        fixture.server.runPosted()

        assertEquals(listOf("world", "lease"), settled)
        assertEquals(listOf("clear"), fixture.state.events)
        assertFalse(fixture.submit("after") {})
    }

    /** 在其他執行緒處置時只執行不碰世界的結算動作。 */
    @Test
    fun `disposal on another thread skips world actions`() {
        val fixture = Fixture()
        val settled = mutableListOf<String>()
        fixture.queue.submit("queued") {
            PresentationAdmission(
                body = {},
                settlement = listOf(
                    PresentationSettlementAction("world", worldAffine = true) { settled += "world" },
                    PresentationSettlementAction("lease", worldAffine = false) { settled += "lease" },
                ),
            )
        }

        onOtherThread { fixture.queue.dispose(clearSession = false) }

        assertEquals(listOf("lease"), settled)
    }

    /** 處置等正在進行的效果區段結束才推進；之後的效果區段不執行。處置者在效果鎖前排隊之後才放行效果區段。 */
    @Test
    fun `disposal waits for a running effect and later effects do not run`() {
        val fixture = Fixture()
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        val disposed = CountDownLatch(1)
        var second = true
        fixture.queue.submit("effects") {
            PresentationAdmission(
                body = { context ->
                    context.effect {
                        inside.countDown()
                        release.await()
                    }
                    second = context.effect { }
                },
            )
        }
        val disposing = CountDownLatch(1)
        val disposer = worker {
            inside.await()
            disposing.countDown()
            fixture.queue.dispose(clearSession = true)
            disposed.countDown()
        }

        val waitedForEffect = AtomicBoolean(false)
        val waiter = worker {
            try {
                disposing.await()
                awaitQueuedForEffectLock(fixture, disposer)
                waitedForEffect.set(disposed.count == 1L)
            } finally {
                release.countDown()
            }
        }
        fixture.server.runPosted()
        disposer.finish()
        waiter.finish()

        assertTrue(waitedForEffect.get(), "Disposal must wait for the running effect")
        assertEquals(0L, disposed.count)
        assertFalse(second)
        assertEquals(listOf("clear"), fixture.state.events, "Disposal acquired the effect lock instead of abandoning the queue")
    }

    /**
     * 等不到效果鎖時放棄：處置返回、之後不再有效果區段開始，未結算的項目不在其他執行緒結算。
     *
     * 處置者在效果鎖前排隊之後才讓等待到期；效果區段在處置返回之後才結束。
     */
    @Test
    fun `disposal abandons the queue when an effect never finishes`() {
        val fixture = Fixture()
        val inside = CountDownLatch(1)
        val release = CountDownLatch(1)
        var later = true
        var settled = false
        fixture.queue.submit("stuck") {
            PresentationAdmission(
                body = { context ->
                    context.effect {
                        inside.countDown()
                        release.await()
                    }
                    later = context.effect { }
                },
            )
        }
        fixture.queue.submit("queued") {
            PresentationAdmission(body = {}, settlement = listOf(PresentationSettlementAction("settle", worldAffine = false) { settled = true }))
        }
        val disposer = worker {
            inside.await()
            try {
                fixture.queue.dispose(clearSession = true)
            } finally {
                release.countDown()
            }
        }
        val expirer = worker { expireFenceWait(fixture, disposer) }

        fixture.server.runPosted()
        disposer.finish()
        expirer.finish()

        assertFalse(later)
        assertFalse(settled)
        assertEquals(emptyList(), fixture.state.events, "An abandoned queue skips the session cleanup")
    }

    /** 效果區段內同步觸發處置（重入）不算獨佔，直接放棄；外層區段之後的效果不執行。 */
    @Test
    fun `disposal from inside an effect abandons the queue`() {
        val fixture = Fixture()
        var later = true
        fixture.submitWith("reentrant") { context ->
            context.effect { fixture.queue.dispose(clearSession = true) }
            later = context.effect { }
        }

        fixture.server.runPosted()

        assertFalse(later)
        assertEquals(emptyList(), fixture.state.events)
    }

    /** 已被中斷的執行緒呼叫處置：照常取得效果鎖並處置，返回後恢復中斷狀態。 */
    @Test
    fun `an interrupted caller still disposes and keeps its interrupt`() {
        val fixture = Fixture()
        val interrupted = AtomicBoolean(false)

        onOtherThread {
            Thread.currentThread().interrupt()
            fixture.queue.dispose(clearSession = true)
            interrupted.set(Thread.currentThread().isInterrupted)
        }

        assertTrue(interrupted.get())
        assertEquals(listOf("clear"), fixture.state.events)
    }

    /** 處置者等待效果鎖時被中斷：以扣掉已過時間的剩餘時間再等，取得效果鎖後照常處置，返回後恢復中斷狀態。 */
    @Test
    fun `an interrupted fence wait continues with the remaining time`() {
        val fixture = Fixture()
        val beforeInterrupt = 10.seconds
        fixture.lockWait.beforeNextWait = {
            fixture.time += beforeInterrupt
            throw InterruptedException("simulated")
        }
        val interrupted = AtomicBoolean(false)

        onOtherThread {
            fixture.queue.dispose(clearSession = true)
            interrupted.set(Thread.currentThread().isInterrupted)
        }

        assertEquals(listOf(TablePresentationQueue.FENCE_WAIT, TablePresentationQueue.FENCE_WAIT - beforeInterrupt), fixture.lockWait.timeouts.toList())
        assertTrue(interrupted.get())
        assertEquals(listOf("clear"), fixture.state.events)
    }

    /** 本體中的延遲以世界 tick 計時；退休時尚未到期的計時把手被處置，之後不再恢復。 */
    @Test
    fun `delays follow the tick clock and are disposed on retirement`() {
        val fixture = Fixture()
        val steps = mutableListOf<String>()
        fixture.submitWith("delayed") {
            steps += "before"
            delay(100.milliseconds)
            steps += "after"
            delay(1.seconds)
            steps += "never"
        }
        fixture.server.runPosted()

        fixture.clock.advance(100.milliseconds)
        fixture.server.runExecuted()
        assertEquals(listOf("before", "after"), steps)

        fixture.queue.dispose(clearSession = false)
        fixture.clock.advance(1.seconds)
        fixture.server.runExecuted()

        assertEquals(listOf("before", "after"), steps)
        assertEquals(0, fixture.clock.pending, "Retirement disposes the pending tick handle")
    }

    /** 停機等待在佇列閒置時恢復。 */
    @Test
    fun `awaiting idle resumes once every entry settled`() {
        val fixture = Fixture()
        val release = CompletableDeferred<Unit>()
        fixture.submit("work") { release.await() }
        fixture.server.runPosted()
        var idle = false

        CoroutineScope(Dispatchers.Unconfined).launch {
            fixture.queue.awaitIdle()
            idle = true
        }
        assertFalse(idle)
        release.complete(Unit)
        fixture.queue.onTickEnd { true }

        assertTrue(idle)
    }

    /** 處置之後不再開始 session，加入一律被拒絕；同一個佇列開始第二個 session 是錯誤。 */
    @Test
    fun `a disposed queue never starts and a second start is refused`() {
        val unstarted = Fixture(start = false)
        unstarted.queue.dispose(clearSession = false)
        unstarted.queue.startSession(unstarted.server)

        assertFalse(unstarted.submit("after the fence") {})

        val started = Fixture()
        assertFailsWith<IllegalStateException> { started.queue.startSession(started.server) }
    }

    /** 退休時一個結算單位丟出 [Error]，其他項目照常結算、呈現狀態照常清除，佇列仍轉為已處置；[Error] 最後才丟出。 */
    @Test
    fun `a failing retirement unit does not strand the other entries`() {
        val fixture = Fixture()
        val settled = mutableListOf<String>()
        fixture.queue.submit("broken") {
            PresentationAdmission(body = {}, settlement = listOf(PresentationSettlementAction("fails", worldAffine = false) { throw AssertionError("boom") }))
        }
        fixture.queue.submit("later") {
            PresentationAdmission(body = {}, settlement = listOf(PresentationSettlementAction("lease", worldAffine = false) { settled += "later" }))
        }

        assertFailsWith<AssertionError> { fixture.queue.dispose(clearSession = true) }
        fixture.queue.dispose(clearSession = true)

        assertEquals(listOf("later"), settled)
        assertEquals(listOf("clear"), fixture.state.events, "The session is cleared once and the queue ends disposed")
    }

    /** 致命拆除的一個單位丟出 [Error]：後面的單位照常執行、重擺修復照常授予，失敗只記錄，不丟給 tick。 */
    @Test
    fun `a failing fatal teardown unit is contained at the tick end`() {
        val fixture = Fixture()
        fixture.state.teardownFailure = AssertionError("teardown failed")
        fixture.state.debt = 1
        fixture.submit("fatal") { throw OutOfMemoryError("simulated") }
        fixture.server.runPosted()

        fixture.queue.onTickEnd { true }

        assertEquals(listOf("teardown"), fixture.state.events)
        assertEquals(0, fixture.state.debt, "Repair is granted after the teardown finished")
    }

    /** 期限到時的致命退休失敗也只記錄，同一批到期的其他排程照常執行。 */
    @Test
    fun `a failing retirement at the deadline does not break other due callbacks`() {
        val fixture = Fixture()
        fixture.state.teardownFailure = AssertionError("teardown failed")
        val never = CompletableDeferred<Unit>()
        fixture.submit("stuck") { withContext(NonCancellable) { never.await() } }
        fixture.submit("fatal") { throw OutOfMemoryError("simulated") }
        fixture.server.runPosted()
        var other = false
        fixture.clock.scheduleAfter(TablePresentationQueue.FATAL_SETTLE_TIMEOUT) { other = true }

        fixture.clock.advance(TablePresentationQueue.FATAL_SETTLE_TIMEOUT)

        assertTrue(other)
        assertEquals(listOf("teardown"), fixture.state.events)
    }

    /** 一個撤銷丟出 [Error] 時，其他撤銷照常執行；[Error] 走致命錯誤路徑並丟給加入的呼叫者。 */
    @Test
    fun `a failing rollback does not skip the other rollbacks`() {
        val fixture = Fixture()
        val events = mutableListOf<String>()

        assertFailsWith<AssertionError> {
            fixture.queue.submit("refused") { preparation ->
                preparation.onRollback("first") { events += "first" }
                preparation.onRollback("second") { throw AssertionError("rollback failed") }
                null
            }
        }

        assertEquals(listOf("first"), events)
        assertFalse(fixture.submit("after") {}, "The rollback error is fatal")
    }

    /** 從未開始 session 的佇列：只有第一個處置者決定是否清除，清除最多一次。 */
    @Test
    fun `an unstarted queue clears at most once for the first disposer`() {
        val clearing = Fixture(start = false)
        clearing.queue.dispose(clearSession = true)
        clearing.queue.dispose(clearSession = true)
        assertEquals(listOf("clear"), clearing.state.events)

        val fenced = Fixture(start = false)
        fenced.queue.dispose(clearSession = false)
        fenced.queue.dispose(clearSession = true)
        assertEquals(emptyList(), fenced.state.events)
    }

    /** 放棄時處置計時把手丟出 [Error]，已在等待閒置的呼叫者照常恢復，[Error] 交給處置的呼叫者。 */
    @Test
    fun `a failure while abandoning still resumes idle waiters`() {
        val fixture = Fixture()
        var thrown: Throwable? = null
        fixture.submitWith("reentrant") { context ->
            coroutineScope {
                launch(start = CoroutineStart.UNDISPATCHED) { delay(1.seconds) }
                fixture.clock.disposeFailure = AssertionError("dispose failed")
                context.effect { thrown = runCatching { fixture.queue.dispose(clearSession = true) }.exceptionOrNull() }
            }
        }
        var idle = false
        CoroutineScope(Dispatchers.Unconfined).launch {
            fixture.queue.awaitIdle()
            idle = true
        }
        assertFalse(idle)

        fixture.server.runPosted()

        assertTrue(idle)
        assertTrue(thrown is AssertionError, "The abandon error reaches the disposer: $thrown")
    }

    /**
     * 伺服器執行緒等另一個執行緒的效果區段時處置者到達：伺服器執行緒不再等待，效果區段不執行。
     *
     * 伺服器執行緒在效果鎖前排隊之後處置者才開始；處置者在效果鎖前排隊、伺服器執行緒的效果區段也返回之後，佔用者才放開。
     */
    @Test
    fun `a server effect yields when a disposer arrives while it waits`() {
        val fixture = Fixture()
        val holding = CountDownLatch(1)
        val releaseHolder = CountDownLatch(1)
        val disposing = CountDownLatch(1)
        val serverThread = Thread.currentThread()
        val serverEffectReturned = AtomicBoolean(false)
        var ran = true
        val disposer = worker {
            try {
                holding.await()
                awaitQueuedForEffectLock(fixture, serverThread) { serverEffectReturned.get() }
            } finally {
                disposing.countDown()
            }
            fixture.queue.dispose(clearSession = true)
        }
        val releaser = worker {
            try {
                disposing.await()
                awaitQueuedForEffectLock(fixture, disposer)
                // 伺服器執行緒在處置者仍等待時就讓出，不是等到處置完成才放棄。
                while (!serverEffectReturned.get()) Thread.onSpinWait()
            } finally {
                releaseHolder.countDown()
            }
        }
        fixture.submitWith("split") { context ->
            coroutineScope {
                launch(Dispatchers.Default) {
                    context.effect {
                        holding.countDown()
                        releaseHolder.await()
                    }
                }
                holding.await()
                ran = context.effect { }
                serverEffectReturned.set(true)
            }
        }

        fixture.server.runPosted()
        releaser.finish()
        disposer.finish()

        assertFalse(ran)
        assertEquals(listOf("clear"), fixture.state.events, "Disposal acquired the effect lock instead of abandoning the queue")
    }

    /** 被丟棄的項目正在結算時，等待閒置不會提早恢復。 */
    @Test
    fun `awaiting idle waits for a running settlement of a discarded entry`() {
        val fixture = Fixture()
        val observed = mutableListOf<String>()
        fixture.queue.submit("discarded") {
            PresentationAdmission(
                body = {},
                settlement = listOf(
                    element = PresentationSettlementAction("observe", worldAffine = false) {
                        CoroutineScope(Dispatchers.Unconfined).launch {
                            fixture.queue.awaitIdle()
                            observed += "idle"
                        }
                        observed += "settling"
                    },
                ),
            )
        }
        fixture.queue.close()

        fixture.server.runPosted()

        assertEquals(listOf("settling", "idle"), observed)
    }

    /** tick 時鐘無法排程延遲時，本體的延遲直接失敗，不留下計時記錄；項目照常結算。 */
    @Test
    fun `a delay that cannot be scheduled fails the body without a timer`() {
        val fixture = Fixture()
        val steps = mutableListOf<String>()
        fixture.clock.failSchedules = true
        fixture.queue.submit("delayed") {
            PresentationAdmission(
                body = {
                    try {
                        delay(100.milliseconds)
                    } catch (failure: IllegalStateException) {
                        steps += "failed"
                        throw failure
                    }
                },
                settlement = listOf(PresentationSettlementAction("settle", worldAffine = false) { steps += "settled" }),
            )
        }

        repeat(2) { fixture.server.runPosted() }
        fixture.clock.failSchedules = false
        fixture.queue.dispose(clearSession = false)

        assertEquals(listOf("failed", "settled"), steps)
        assertEquals(0, fixture.clock.pending)
    }

    /** 致命錯誤的退休期限無法排定時，下一次 tick 結束就退休，不等卡住的工作。 */
    @Test
    fun `a fatal retirement without a deadline retires at the next tick end`() {
        val fixture = Fixture()
        val never = CompletableDeferred<Unit>()
        var settled = false
        fixture.queue.submit("stuck") {
            PresentationAdmission(
                body = { withContext(NonCancellable) { never.await() } },
                settlement = listOf(PresentationSettlementAction("settle", worldAffine = true) { settled = true }),
            )
        }
        fixture.submit("fatal") { throw OutOfMemoryError("simulated") }
        fixture.clock.failSchedules = true
        fixture.server.runPosted()

        fixture.queue.onTickEnd { true }

        assertTrue(settled)
        assertEquals(listOf("teardown"), fixture.state.events)
    }

    /** session 自己的主執行緒工作丟出例外時走致命錯誤路徑。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a throwing session task is fatal`() {
        val fixture = Fixture()
        val dispatcher = CompletableDeferred<CoroutineDispatcher>()
        fixture.submit("captures") {
            dispatcher.complete(checkNotNull(currentCoroutineContext()[ContinuationInterceptor]) as CoroutineDispatcher)
        }
        fixture.server.runPosted()

        onOtherThread { dispatcher.getCompleted().dispatch(EmptyCoroutineContext, Runnable { throw OutOfMemoryError("simulated") }) }
        fixture.server.runExecuted()
        fixture.queue.onTickEnd { true }

        assertFalse(fixture.submit("after") {})
        assertEquals(listOf("teardown"), fixture.state.events)
    }

    /**
     * 處置者在其他執行緒持有效果鎖、卡在結算時，伺服器執行緒的效果區段不等待，直接不執行。
     *
     * 停住的結算在伺服器執行緒的效果區段返回之後才放行。
     */
    @Test
    fun `the server thread does not wait for a disposer holding the effect lock`() {
        val fixture = Fixture()
        val inside = CountDownLatch(1)
        val blocking = CountDownLatch(1)
        val release = CountDownLatch(1)
        var ran = true
        fixture.submitWith("running") { context ->
            inside.countDown()
            blocking.await()
            ran = context.effect { }
            release.countDown()
        }
        fixture.queue.submit("queued") {
            PresentationAdmission(
                body = {},
                settlement = listOf(
                    element = PresentationSettlementAction("stalls", worldAffine = false) {
                        blocking.countDown()
                        release.await()
                    },
                ),
            )
        }
        val disposer = worker {
            inside.await()
            fixture.queue.dispose(clearSession = false)
        }

        fixture.server.runPosted()
        disposer.finish()

        assertFalse(ran)
    }

    /** 效果區段的條件執行期間佇列被放棄時，條件成立也不執行區塊。處置者在效果鎖前排隊之後才讓等待到期。 */
    @Test
    fun `an effect does not run when the queue is abandoned while its condition runs`() {
        val fixture = Fixture()
        val inside = CountDownLatch(1)
        val abandoned = CountDownLatch(1)
        var ran = false
        fixture.submitWith("guarded") { context ->
            context.effect(
                condition = {
                    inside.countDown()
                    abandoned.await()
                    true
                },
            ) { ran = true }
        }
        val disposer = worker {
            inside.await()
            try {
                fixture.queue.dispose(clearSession = false)
            } finally {
                abandoned.countDown()
            }
        }
        val expirer = worker { expireFenceWait(fixture, disposer) }

        fixture.server.runPosted()
        disposer.finish()
        expirer.finish()

        assertFalse(ran)
    }

    /**
     * 停機抽取遇到一直有工作的呈現佇列時，不等待，仍在時限到時返回。
     *
     * 項目每次都把自己的下一步排回佇列，所以每一輪都有工作；每一批全域工作讓時間前進 50 ms，時限 200 ms 在第四批之後到。
     */
    @Test
    fun `the stop drain returns at its deadline while presentation work keeps coming`() {
        val fixture = Fixture()
        fixture.submit("busy") {
            while (true) requeueSelf()
        }
        val time = ManualTimeSource()
        val global = AdvancingDrain(time, step = 50.milliseconds, maxBatches = 4)
        val drain = PresentationAwareDrain(dispatcherDrain = global, queue = fixture.queue, timeSource = time)

        val done = try {
            drain.drainUntil(isDone = { false }, timeout = 200.milliseconds)
        } finally {
            fixture.queue.dispose(clearSession = false)
        }

        assertFalse(done)
        assertEquals(4, global.batches)
    }

    /** 停機抽取的等待逾時就直接返回，不再開始下一輪；逾時當下才排入的工作不執行。 */
    @Test
    fun `the stop drain stops at a timed-out wait without another round`() {
        val fixture = Fixture()
        var ran = false
        val time = ManualTimeSource()
        val drain = PresentationAwareDrain(
            dispatcherDrain = TimingOutDrain(time) { fixture.submit("late") { ran = true } },
            queue = fixture.queue,
            timeSource = time,
        )

        val done = drain.drainUntil(isDone = { false }, timeout = 50.milliseconds)

        assertFalse(done)
        assertFalse(ran)
    }

    /**
     * 期限到時效果鎖被另一個執行緒的效果區段佔用：期限回呼不等待，同時到期的其他排程照常執行；佔用結束後的 tick 結束才退休。
     *
     * 佔用者在期限回呼與 tick 結束都返回之後才放行。
     */
    @Test
    fun `a contended effect lock at the fatal deadline does not stall the tick`() {
        val fixture = Fixture()
        val holding = CountDownLatch(1)
        val releaseHolder = CountDownLatch(1)
        val child = CompletableDeferred<Job>()
        fixture.submitWith("holder") { context ->
            coroutineScope {
                child.complete(
                    value = launch(Dispatchers.Default) {
                        context.effect {
                            holding.countDown()
                            releaseHolder.await()
                        }
                    },
                )
            }
        }
        fixture.server.runPosted()
        var other = false
        try {
            holding.await()
            assertFailsWith<OutOfMemoryError> { fixture.queue.submit("fatal") { throw OutOfMemoryError("simulated") } }
            fixture.clock.scheduleAfter(TablePresentationQueue.FATAL_SETTLE_TIMEOUT) { other = true }

            fixture.clock.advance(TablePresentationQueue.FATAL_SETTLE_TIMEOUT)
            fixture.queue.onTickEnd { true }

            assertTrue(other)
            assertEquals(emptyList(), fixture.state.events, "Retirement waits until the effect lock is free")
        } finally {
            releaseHolder.countDown()
            runBlocking { child.await().join() }
        }
        fixture.queue.onTickEnd { true }
        assertEquals(listOf("teardown"), fixture.state.events)
    }

    /** 恢復一個等待者時派送失敗，其他等待者照常恢復，致命拆除照常完成。 */
    @Test
    fun `a failing waiter resume does not strand the fatal retirement`() {
        val fixture = Fixture()
        val never = CompletableDeferred<Unit>()
        fixture.submit("stuck") { withContext(NonCancellable) { never.await() } }
        fixture.server.runPosted()
        CoroutineScope(ThrowingDispatcher).launch(start = CoroutineStart.UNDISPATCHED) { fixture.queue.awaitIdle() }
        var resumed = false
        CoroutineScope(Dispatchers.Unconfined).launch {
            fixture.queue.awaitIdle()
            resumed = true
        }
        assertFailsWith<OutOfMemoryError> { fixture.queue.submit("fatal") { throw OutOfMemoryError("simulated") } }

        fixture.clock.advance(TablePresentationQueue.FATAL_SETTLE_TIMEOUT)

        assertTrue(resumed)
        assertEquals(listOf("teardown"), fixture.state.events)
    }

    /** 處置時一個清除單位丟出 [Error]，後面的單位照常執行，[Error] 交給處置的呼叫者。 */
    @Test
    fun `a failing clear unit does not skip the other clears`() {
        val fixture = Fixture()
        fixture.state.clearFailure = AssertionError("clear failed")

        assertFailsWith<AssertionError> { fixture.queue.dispose(clearSession = true) }

        assertEquals(listOf("clear"), fixture.state.events)
    }

    /** 正常停機抽取的等待在時限之後才醒來並看到工作時，不再開始下一輪。 */
    @Test
    fun `the stop drain does not start a round after a late wake`() {
        val fixture = Fixture()
        var ran = false
        val time = ManualTimeSource()
        val drain = PresentationAwareDrain(
            dispatcherDrain = LateWakeDrain(time) { fixture.submit("late") { ran = true } },
            queue = fixture.queue,
            timeSource = time,
        )

        val done = drain.drainUntil(isDone = { false }, timeout = 50.milliseconds)

        assertFalse(done)
        assertFalse(ran)
    }

    /** 清除單位內重入處置使佇列被放棄時，剩下的清除單位不再執行。 */
    @Test
    fun `clear units stop once the queue is abandoned`() {
        val fixture = Fixture()
        fixture.state.beforeClear = { fixture.queue.dispose(clearSession = false) }

        fixture.queue.dispose(clearSession = true)

        assertEquals(emptyList(), fixture.state.events)
    }

    /**
     * 停機抽取時唯一的工作是結算、效果鎖被其他執行緒佔用：等待不因這筆結算醒來，不反覆空轉。
     *
     * 全域抽取的等待先確認條件，條件不成立才讓時間直接到期。不等待的批次超過上限時測試失敗。
     */
    @Test
    fun `the stop drain waits instead of spinning on a contended settlement`() {
        val fixture = Fixture()
        val holding = CountDownLatch(1)
        val releaseHolder = CountDownLatch(1)
        val holder = CompletableDeferred<Job>()
        fixture.submitWith("detached") { context ->
            holder.complete(
                value = CoroutineScope(Dispatchers.Default).launch {
                    context.effect {
                        holding.countDown()
                        releaseHolder.await()
                    }
                },
            )
            // 本體在另一個執行緒佔住效果鎖之後才結束，結算才會遇到被佔用的鎖。
            holding.await()
        }
        fixture.server.runPosted()
        fixture.server.runExecuted()
        val time = ManualTimeSource()
        val global = CountingDrain(time)
        val drain = PresentationAwareDrain(dispatcherDrain = global, queue = fixture.queue, timeSource = time)

        val done = try {
            assertTrue(fixture.queue.hasStopWork(), "The finished entry waits for its settlement")
            drain.drainUntil(isDone = { false }, timeout = 200.milliseconds)
        } finally {
            releaseHolder.countDown()
            runBlocking { holder.await().join() }
        }

        assertFalse(done)
        assertEquals(1, global.waits, "The stop drain waits once until its deadline")
    }

    /** 停機抽取在呈現佇列有工作時不等待，工作播完、條件成立就返回。時間不前進，所以不會逾時。 */
    @Test
    fun `the stop drain plays presentation work until the condition holds`() {
        val fixture = Fixture()
        val steps = mutableListOf<String>()
        fixture.submit("hops") {
            repeat(3) { withContext(Dispatchers.Default) { } }
            steps += "done"
        }
        val drain = PresentationAwareDrain(dispatcherDrain = PollingDrain(), queue = fixture.queue, timeSource = ManualTimeSource())

        val done = drain.drainUntil(isDone = { steps.isNotEmpty() && !fixture.queue.hasStopWork() }, timeout = 5.seconds)

        assertTrue(done)
        assertEquals(listOf("done"), steps)
    }

    /**
     * 把自己的下一步交給目前的派送器再暫停，下一批抽取才繼續。
     *
     * 在伺服器執行緒上派送會立刻執行，所以從另一個執行緒派送，等它排入 session 的工作佇列之後才暫停。
     */
    private suspend fun requeueSelf() {
        val context = currentCoroutineContext()
        val dispatcher = checkNotNull(context[ContinuationInterceptor]) as CoroutineDispatcher
        suspendCancellableCoroutine { continuation ->
            thread { dispatcher.dispatch(context, Runnable { continuation.resume(Unit) }) }.join()
        }
    }

    /**
     * 在另一個執行緒執行並等它結束，失敗照常丟出。
     *
     * @param block 執行內容。
     */
    private fun onOtherThread(block: () -> Unit) {
        worker(block).finish()
    }

    /**
     * 在另一個執行緒開始執行。
     *
     * @param block 執行內容。
     * @return 執行中的工作。
     */
    private fun worker(block: () -> Unit): Worker = Worker(block)

    /**
     * 等到 [disposer] 在目前 session 的效果鎖前排隊。期間它結束就失敗：它沒有等待效果鎖。
     *
     * @param fixture 佇列所在的測試環境。
     * @param disposer 執行處置的工作。
     */
    private fun awaitQueuedForEffectLock(fixture: Fixture, disposer: Worker) {
        awaitQueuedForEffectLock(fixture, disposer.thread) { !disposer.thread.isAlive }
    }

    /**
     * 等到 [thread] 在目前 session 的效果鎖前排隊。期間 [gaveUp] 成立就失敗：它沒有等待效果鎖。
     *
     * @param fixture 佇列所在的測試環境。
     * @param thread 要等待的執行緒。
     * @param gaveUp 確認那個執行緒已不再等待效果鎖。
     */
    private fun awaitQueuedForEffectLock(fixture: Fixture, thread: Thread, gaveUp: () -> Boolean) {
        while (!fixture.queue.isQueuedForEffectLock(thread)) {
            check(!gaveUp()) { "${thread.name} stopped without waiting for the effect lock" }
            Thread.onSpinWait()
        }
    }

    /**
     * 等 [disposer] 在效果鎖前排隊之後，讓它等待效果鎖到期。
     *
     * @param fixture 佇列所在的測試環境。
     * @param disposer 執行處置的工作。
     */
    private fun expireFenceWait(fixture: Fixture, disposer: Worker) {
        awaitQueuedForEffectLock(fixture, disposer)
        fixture.lockWait.expire()
    }

    /**
     * 另一個執行緒上的工作，記下它的失敗。
     *
     * @param block 執行內容。
     */
    private class Worker(block: () -> Unit) {
        /** 工作丟出的失敗。 */
        @Volatile
        private var failure: Throwable? = null

        /** 執行工作的執行緒。 */
        val thread = Thread {
            try {
                block()
            } catch (thrown: Throwable) {
                failure = thrown
            }
        }.apply { start() }

        /** 等工作結束，並丟出它的失敗。 */
        fun finish() {
            thread.join()
            failure?.let { throw it }
        }
    }

    /**
     * 測試用的全域主執行緒抽取：不等待的批次超過 [MAX_BATCHES] 就失敗。需要等待時先確認條件：已成立就不讓時間前進直接返回，
     * 否則讓時間直接到期再回報條件。
     *
     * @property time 停機抽取使用的時間來源。
     */
    private class CountingDrain(private val time: ManualTimeSource) : MainThreadDrain {
        /** 需要等待的次數。 */
        var waits = 0

        /** 不等待的批次數。 */
        private var batches = 0

        override fun drainUntil(isDone: () -> Boolean, timeout: Duration): Boolean {
            if (timeout == Duration.ZERO) {
                check(++batches <= MAX_BATCHES) { "The stop drain ran $batches global batches without waiting" }
                return isDone()
            }
            waits++
            if (isDone()) return true
            time += timeout
            return isDone()
        }

        /** [MAX_BATCHES] 所在的伴生物件。 */
        private companion object {
            /** 允許的不等待批次數，遠多於不空轉的實作需要的次數。 */
            const val MAX_BATCHES = 10
        }
    }

    /** 測試用的全域主執行緒抽取：沒有全域工作，等待時反覆確認條件直到成立，不會逾時。 */
    private class PollingDrain : MainThreadDrain {
        override fun drainUntil(isDone: () -> Boolean, timeout: Duration): Boolean {
            while (!isDone()) Thread.onSpinWait()
            return true
        }
    }

    /**
     * 測試用的全域主執行緒抽取：沒有全域工作，每一批不等待的抽取都讓時間前進 [step] 再回報條件。
     * 被要求等待，或批次超過 [maxBatches] 時測試失敗。
     *
     * @property time 停機抽取使用的時間來源。
     * @property step 每次前進的長度。
     * @property maxBatches 允許的批次數。
     */
    private class AdvancingDrain(private val time: ManualTimeSource, private val step: Duration, private val maxBatches: Int) : MainThreadDrain {
        /** 不等待的批次數。 */
        var batches = 0

        override fun drainUntil(isDone: () -> Boolean, timeout: Duration): Boolean {
            check(timeout == Duration.ZERO) { "The stop drain waited although presentation work was ready" }
            check(++batches <= maxBatches) { "The stop drain kept running batches past its deadline" }
            time += step
            return isDone()
        }
    }

    /**
     * 測試用的全域主執行緒抽取：不等待的一批立即返回；需要等待時讓時間到期，在返回逾時之前呼叫 [onTimeout]。
     *
     * @property time 停機抽取使用的時間來源。
     * @property onTimeout 逾時當下排入工作。
     */
    private class TimingOutDrain(private val time: ManualTimeSource, private val onTimeout: () -> Unit) : MainThreadDrain {
        override fun drainUntil(isDone: () -> Boolean, timeout: Duration): Boolean {
            if (timeout == Duration.ZERO) return isDone()
            time += timeout
            onTimeout()
            return false
        }
    }

    /**
     * 測試用的全域主執行緒抽取：不等待的一批立即返回；需要等待時讓時間越過時限，排入工作後回報條件成立。
     *
     * @property time 停機抽取使用的時間來源。
     * @property onWake 醒來時排入工作。
     */
    private class LateWakeDrain(private val time: ManualTimeSource, private val onWake: () -> Unit) : MainThreadDrain {
        override fun drainUntil(isDone: () -> Boolean, timeout: Duration): Boolean {
            if (timeout == Duration.ZERO) return isDone()
            time += timeout + LATE_WAKE
            onWake()
            return true
        }

        /** [LATE_WAKE] 所在的伴生物件。 */
        private companion object {
            /** 醒來時超過時限的長度。 */
            val LATE_WAKE = 20.milliseconds
        }
    }

    /** 處置者等待效果鎖的測試替身：測試呼叫 [expire] 之前一直嘗試取得；之後再嘗試一次，以那次的結果回報。 */
    private class ControlledLockWait : PresentationEffectLockWait {
        /** 每次等待收到的剩餘時間，依呼叫順序。 */
        val timeouts = CopyOnWriteArrayList<Duration>()

        /** 不為 null 時，下一次等待先執行它一次，例如丟出中斷。 */
        @Volatile
        var beforeNextWait: (() -> Unit)? = null

        /** 測試是否已讓等待到期。 */
        private val expired = AtomicBoolean(false)

        /** 讓之後的等待到期。 */
        fun expire() {
            expired.set(true)
        }

        override fun tryLock(lock: ReentrantLock, timeout: Duration): Boolean {
            timeouts += timeout
            beforeNextWait?.let { action ->
                beforeNextWait = null
                action()
            }
            while (!expired.get()) {
                if (lock.tryLock(ATTEMPT.inWholeNanoseconds, TimeUnit.NANOSECONDS)) return true
            }
            return lock.tryLock()
        }

        /** [ATTEMPT] 所在的伴生物件。 */
        private companion object {
            /** 每次嘗試取得的等待長度。只影響反應快慢，不影響結果。 */
            val ATTEMPT = 1.milliseconds
        }
    }

    /** 派送一律丟出 [AssertionError] 的派送器。 */
    private object ThrowingDispatcher : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable): Unit = throw AssertionError("dispatch failed")
    }

    /** 記錄清理呼叫的 session 呈現狀態。 */
    private class RecordingSessionState : TablePresentationSessionState<FakeServerThread> {
        /** 依序記錄的呼叫。 */
        val events = mutableListOf<String>()

        /** 欠下的重擺次數。 */
        var debt = 0

        /** 不為 null 時，清除的第一個單位丟出這個失敗。 */
        var clearFailure: Throwable? = null

        /** 不為 null 時，在記錄的清除單位之前多一個執行它的單位。 */
        var beforeClear: (() -> Unit)? = null

        override fun clearSession(): List<Pair<String, () -> Unit>> = listOfNotNull(
            clearFailure?.let { failure -> "broken clear" to { throw failure } },
            beforeClear?.let { action -> "before clear" to action },
            "clear" to { events += "clear" },
        )

        /** 不為 null 時，拆除的第一個單位丟出這個失敗。 */
        var teardownFailure: Throwable? = null

        override fun fatalTeardown(): List<Pair<String, () -> Unit>> = listOfNotNull(
            teardownFailure?.let { failure -> "broken" to { throw failure } },
            "teardown" to { events += "teardown" },
        )

        override fun hasRepairDebt(): Boolean = debt > 0

        /** 每次修復收到的伺服器。 */
        val repairedWorlds = mutableListOf<FakeServerThread>()

        override fun repair(world: FakeServerThread) {
            repairedWorlds += world
            debt--
        }
    }

    /**
     * 一份佇列與它的測試替身。處置者等待效果鎖時，只有測試呼叫 [ControlledLockWait.expire] 才會到期。
     *
     * @param start 是否開始 session。
     * @param separateWatchdog 致命退休期限是否使用與 tick 時鐘分開的排程。
     */
    private class Fixture(start: Boolean = true, separateWatchdog: Boolean = false) {
        /** 計算處置等待剩餘時間的時間來源，只在測試推進時前進。 */
        val time = ManualTimeSource()

        /** 處置者等待效果鎖的方式。 */
        val lockWait = ControlledLockWait()

        /** 伺服器執行緒。 */
        val server = FakeServerThread()

        /** tick 時鐘。 */
        val clock = FakeTickScheduler()

        /** 致命退休期限的排程；沒有分開時就是 [clock]。 */
        val watchdog = if (separateWatchdog) FakeTickScheduler() else clock

        /** 是否准許開始新的項目，例如世界沒有凍結。 */
        var admitted = true

        /** session 呈現狀態。 */
        val state = RecordingSessionState()

        /** 受測的佇列。 */
        val queue = TablePresentationQueue<FakeServerThread>(
            tickScheduler = clock,
            sessionState = state,
            timeSource = time,
            effectLockWait = lockWait,
            watchdogScheduler = watchdog,
            startAdmitted = { admitted },
        ).also { if (start) it.startSession(server) }

        /**
         * 加入一個不需要環境的項目。
         *
         * @param name 項目名稱。
         * @param body 本體。
         * @return 是否被接受。
         */
        fun submit(name: String, body: suspend () -> Unit): Boolean = submitWith(name) { body() }

        /**
         * 加入一個使用環境的項目。
         *
         * @param name 項目名稱。
         * @param body 本體。
         * @return 是否被接受。
         */
        fun submitWith(name: String, body: suspend (PresentationEntryContext<FakeServerThread>) -> Unit): Boolean = queue.submit(name) { PresentationAdmission(body = body) }
    }
}
