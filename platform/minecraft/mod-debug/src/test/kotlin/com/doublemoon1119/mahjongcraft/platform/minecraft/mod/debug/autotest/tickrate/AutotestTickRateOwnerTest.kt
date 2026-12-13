package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutotestTickRateOwnerTest {
    /** 可控的刻速：寫入時提交並通知擁有者，可在提交前後丟例外，或在回呼中做一次外部寫入。 */
    private class FakeControl : AutotestTickRateOwner.Control {
        lateinit var owner: AutotestTickRateOwner
        var value = BASELINE
        var ineligible: String? = null
        var failBeforeCommit = 0
        var failAfterCommit = 0
        var nestedWrite: Long? = null
        var duringWrite: (() -> Unit)? = null
        val writes = mutableListOf<Long>()

        override fun baselineIntervalNanos(): Long = BASELINE

        override fun write(intervalNanos: Long) {
            if (failBeforeCommit > 0) {
                failBeforeCommit--
                throw IllegalStateException("before commit")
            }
            value = intervalNanos
            writes += intervalNanos
            owner.onCommittedWrite()
            duringWrite?.invoke()
            nestedWrite?.let {
                nestedWrite = null
                external(it)
            }
            if (failAfterCommit > 0) {
                failAfterCommit--
                throw IllegalStateException("after commit")
            }
        }

        override fun ineligibility(): String? = ineligible

        fun external(intervalNanos: Long) {
            value = intervalNanos
            owner.onCommittedWrite()
        }
    }

    private val control = FakeControl()
    private val owner = AutotestTickRateOwner(control).also { control.owner = it }

    private fun acquire(): Long {
        val generation = assertNotNull(owner.register().generation)
        owner.runAcquire(generation, FAST)
        return generation
    }

    private fun result(): TickLeaseResult = assertIs<TickLeaseState.Ended>(owner.state()).result

    /** 取得後公布；結束時封存並改回。 */
    @Test
    fun `an acquired lease is published and restored on release`() {
        val generation = acquire()
        val owned = assertIs<TickLeaseState.Owned>(owner.state())
        assertEquals(FAST, owned.intervalNanos)
        assertEquals(FAST, control.value)

        assertTrue(owner.close(generation))
        owner.runRelease(generation)

        assertEquals(TickLeaseOutcome.RESTORED, result().outcome)
        assertNull(result().interference)
        assertNotNull(result().server)
        assertEquals(BASELINE, control.value)
    }

    /** 取得任務開始前就結束：不寫入。 */
    @Test
    fun `cancelling before the acquire task starts skips the write`() {
        val generation = assertNotNull(owner.register().generation)
        owner.close(generation)
        owner.runAcquire(generation, FAST)

        assertEquals(TickLeaseOutcome.NOT_WRITTEN, result().outcome)
        assertTrue(control.writes.isEmpty())
    }

    /** 寫入之後、公布之前結束：同一個任務裡改回，之後的釋放保留第一個結果。 */
    @Test
    fun `cancelling after the write and before publication restores in the acquire task`() {
        owner.afterWriteBeforePublish = { owner.close(it) }
        val generation = acquire()

        assertEquals(TickLeaseOutcome.RESTORED, result().outcome)
        assertEquals(BASELINE, control.value)
        val first = result()
        owner.runRelease(generation)
        assertEquals(first, result())
    }

    /** 取得時不符合資格：不寫入，原因記為干擾。 */
    @Test
    fun `an ineligible server is not written`() {
        control.ineligible = "Frozen"
        acquire()

        assertEquals(TickLeaseOutcome.INELIGIBLE, result().outcome)
        assertEquals("Frozen", result().interference)
        assertTrue(control.writes.isEmpty())
    }

    /** 區網開放進行中時取得被拒；擁有中開始區網開放則失效，結束時改回。 */
    @Test
    fun `LAN publication refuses acquisition and poisons an owned lease`() {
        owner.lanAttemptStarted()
        acquire()
        assertEquals(TickLeaseOutcome.INELIGIBLE, result().outcome)
        owner.lanAttemptFinished()

        val generation = acquire()
        owner.lanAttemptStarted()
        assertIs<TickLeaseState.Closing>(owner.state())
        owner.runRelease(generation)
        owner.lanAttemptFinished()

        assertEquals(TickLeaseOutcome.RESTORED, result().outcome)
        assertEquals("LAN publication", result().interference)
    }

    /** 外部寫入（含同值）讓租約失效；外部的值保留。 */
    @Test
    fun `an external write poisons the lease and keeps its value`() {
        for (external in listOf(40_000_000L, FAST)) {
            val generation = acquire()
            control.external(external)
            owner.runRelease(generation)

            assertEquals(TickLeaseOutcome.EXTERNALLY_SUPERSEDED, result().outcome)
            assertEquals("External tick rate write", result().interference)
            assertEquals(external, control.value)
            control.value = BASELINE
        }
    }

    /** 取得的回呼中有巢狀寫入：那是外部寫入，租約不公布，外部的值保留。 */
    @Test
    fun `a nested write during the acquire callback supersedes the lease`() {
        control.nestedWrite = 40_000_000L
        acquire()

        assertEquals(TickLeaseOutcome.EXTERNALLY_SUPERSEDED, result().outcome)
        assertEquals(40_000_000L, control.value)
        assertNotNull(owner.register().generation)
    }

    /** 取得的寫入在提交前丟例外：沒有寫入，沒有殘留責任。提交後丟例外：改回，記下取得錯誤。 */
    @Test
    fun `acquire write failures before and after commit`() {
        control.failBeforeCommit = 1
        acquire()
        assertEquals(TickLeaseOutcome.NOT_WRITTEN, result().outcome)
        assertNotNull(result().acquireError)

        control.failAfterCommit = 1
        acquire()
        assertEquals(TickLeaseOutcome.RESTORED, result().outcome)
        assertNotNull(result().acquireError)
        assertNull(result().cleanupError)
        assertEquals(BASELINE, control.value)
    }

    /** 改回在提交前失敗：保留殘留責任並拒絕新租約；停止路徑改回，第一個結果不變。 */
    @Test
    fun `a failed restore keeps the cleanup obligation until the server stops`() {
        val generation = acquire()
        owner.close(generation)
        control.failBeforeCommit = 1
        owner.runRelease(generation)
        val first = result()
        assertEquals(TickLeaseOutcome.RESTORE_FAILED, first.outcome)
        assertNotNull(first.cleanupError)
        assertEquals(FAST, control.value)
        assertNotNull(owner.register().refusal)

        owner.serverStopped()

        assertEquals(TickLeaseOutcome.RESTORED, owner.stopCleanup)
        assertEquals(BASELINE, control.value)
        assertEquals(first, result())
        assertNotNull(owner.register().generation)
    }

    /** 取得的 finally 改回也失敗：之後的釋放保留第一個結果，新租約被拒，停止路徑改回。 */
    @Test
    fun `an acquire whose rollback fails leaves the obligation to the stop path`() {
        control.failAfterCommit = 1
        control.failBeforeCommit = 0
        owner.afterWriteBeforePublish = { control.failBeforeCommit = 1 }
        val generation = acquire()
        val first = result()
        assertEquals(TickLeaseOutcome.RESTORE_FAILED, first.outcome)
        assertNotNull(first.acquireError)
        assertNotNull(first.cleanupError)

        owner.runRelease(generation)
        assertEquals(first, result())
        assertNotNull(owner.register().refusal)

        owner.serverStopped()
        assertEquals(TickLeaseOutcome.RESTORED, owner.stopCleanup)
        assertEquals(first, result())
    }

    /** 改回失敗後外部寫入取代：責任結束，可以開始新租約。改回提交後丟例外：記為已改回但通知失敗。 */
    @Test
    fun `restore outcomes after supersession and after a committed restore error`() {
        var generation = acquire()
        owner.close(generation)
        control.failBeforeCommit = 1
        owner.runRelease(generation)
        control.external(40_000_000L)
        assertNotNull(owner.register().generation.also { if (it != null) owner.runAcquire(it, FAST) })

        generation = assertIs<TickLeaseState.Owned>(owner.state()).generation
        owner.close(generation)
        control.failAfterCommit = 1
        owner.runRelease(generation)
        assertEquals(TickLeaseOutcome.RESTORED_WITH_ERROR, result().outcome)
        assertEquals(BASELINE, control.value)
    }

    /** 第一個干擾原因在結束中保留；封存之後的干擾不影響證據。 */
    @Test
    fun `the first interference survives closing and later interference is ignored after sealing`() {
        var generation = acquire()
        owner.close(generation)
        owner.poison("Paused")
        owner.poison("Player joined")
        owner.runRelease(generation)
        assertEquals("Paused", result().interference)

        generation = acquire()
        owner.close(generation)
        owner.runRelease(generation)
        owner.poison("Paused")
        assertNull(result().interference)
    }

    /** 舊世代的釋放碰不到新世代。 */
    @Test
    fun `a stale release does not touch a newer generation`() {
        val old = acquire()
        owner.close(old)
        owner.runRelease(old)
        acquire()

        owner.runRelease(old)

        assertIs<TickLeaseState.Owned>(owner.state())
        assertEquals(FAST, control.value)
    }

    /** 開窗只在伺服器抵達時決定：開窗那次抵達不算，之後以窗口序號排程而抵達、世界推進的刻才算完成。 */
    @Test
    fun `the window opens at a server arrival after the client acknowledgement`() {
        val generation = acquire()
        val sequence = assertIs<TickLeaseState.Owned>(owner.state()).sequence
        // 用戶端確認之前的抵達：不開窗。
        loop(arrivalKnown = false)
        loop()
        assertTrue(!owner.windowOpen(generation, sequence))
        owner.acknowledgeClient(generation, sequence)
        // 這次抵達開窗，本身不算。
        loop()
        assertTrue(owner.windowOpen(generation, sequence))
        // 准入並完成兩刻；一刻世界沒有推進；凍結的一輪准入但沒有推進，它排的下一刻不准入。
        loop()
        loop()
        loop(worldAdvanced = false)
        loop(frozen = true, worldAdvanced = false)
        loop()
        owner.close(generation)
        // 封存前仍計數（准入並完成）。
        loop()
        owner.runRelease(generation)
        loop()

        val server = assertNotNull(result().server)
        assertEquals(2L, server.openedAtArrival)
        assertEquals(5L, server.admitted)
        assertEquals(3L, server.completed)
    }

    /** 用戶端確認在第一次抵達之後才到：下一次抵達開窗。 */
    @Test
    fun `a late client acknowledgement opens the window at the next arrival`() {
        val generation = acquire()
        val sequence = assertIs<TickLeaseState.Owned>(owner.state()).sequence
        loop(arrivalKnown = false)
        loop()
        loop()
        owner.acknowledgeClient(generation, sequence)
        loop()
        loop()
        owner.close(generation)
        owner.runRelease(generation)

        val server = assertNotNull(result().server)
        assertEquals(3L, server.openedAtArrival)
        assertEquals(1L, server.completed)
    }

    /** sprint 清掉排程記號並讓租約失效。 */
    @Test
    fun `a sprint tick clears the schedule and poisons the lease`() {
        val generation = acquire()
        val sequence = assertIs<TickLeaseState.Owned>(owner.state()).sequence
        owner.acknowledgeClient(generation, sequence)
        loop(arrivalKnown = false)
        owner.onSprintTick()
        loop()
        owner.runRelease(generation)

        assertEquals("Sprint", result().interference)
        assertEquals(false, result().server?.opened)
    }

    /** 擁有者建立之前就開始的區網開放：共用的嘗試數讓第一個取得也被拒。 */
    @Test
    fun `a LAN attempt counted before the owner exists refuses the first acquisition`() {
        val lateControl = FakeControl()
        val late = AutotestTickRateOwner(lateControl, AtomicInteger(1)).also { lateControl.owner = it }
        val generation = assertNotNull(late.register().generation)
        late.runAcquire(generation, FAST)

        val ended = assertIs<TickLeaseState.Ended>(late.state()).result
        assertEquals(TickLeaseOutcome.INELIGIBLE, ended.outcome)
        assertEquals("LAN publication in progress", ended.interference)
        assertTrue(lateControl.writes.isEmpty())
    }

    /** 區網開放入口先遞增共用的嘗試數再找擁有者：找擁有者時嘗試數已可見，找到的擁有者失效。 */
    @Test
    fun `the LAN entry increments the shared attempts before poisoning the owner`() {
        val attempts = AtomicInteger()
        val lateControl = FakeControl()
        val late = AutotestTickRateOwner(lateControl, attempts).also { lateControl.owner = it }
        val generation = assertNotNull(late.register().generation)
        late.runAcquire(generation, FAST)
        var attemptsSeenByLookup = -1

        AutotestTickRateOwners.startLanAttempt(attempts) {
            attemptsSeenByLookup = attempts.get()
            late
        }

        assertEquals(1, attemptsSeenByLookup)
        assertEquals("LAN publication", assertIs<TickLeaseState.Closing>(late.state()).interference)
    }

    /** 取得任務沒有被收下：世代直接以未寫入結束，之後才執行的取得任務也不寫入。 */
    @Test
    fun `an unaccepted acquire task ends the generation without writing`() {
        val generation = assertNotNull(owner.register().generation)
        owner.poison(generation, "The connection changed")
        owner.endUnaccepted(generation, "Rejected")

        assertEquals(TickLeaseOutcome.NOT_WRITTEN, result().outcome)
        assertEquals("The connection changed", result().interference)
        owner.runAcquire(generation, FAST)
        assertTrue(control.writes.isEmpty())
        assertEquals(TickLeaseOutcome.NOT_WRITTEN, result().outcome)
    }

    /** 不合法的間隔：不寫入，寫入終止結果。 */
    @Test
    fun `a nonpositive interval ends the generation without writing`() {
        val generation = assertNotNull(owner.register().generation)
        owner.runAcquire(generation, 0L)

        assertEquals(TickLeaseOutcome.NOT_WRITTEN, result().outcome)
        assertNotNull(result().acquireError)
        assertTrue(control.writes.isEmpty())
    }

    /** 取得任務在寫入之後丟出意外的例外：記為干擾、改回，並寫入終止結果，不留在 Writing。 */
    @Test
    fun `an unexpected exception in the acquire task restores and ends the generation`() {
        owner.afterWriteBeforePublish = { throw IllegalStateException("callback") }
        acquire()

        assertEquals(TickLeaseOutcome.RESTORED, result().outcome)
        assertEquals("java.lang.IllegalStateException: callback", result().acquireError)
        assertTrue(result().interference.orEmpty().startsWith("The acquire task failed"))
        assertEquals(BASELINE, control.value)
        assertTrue(!owner.cleanupPending)
    }

    /** 擁有中有刻結束之前沒有主迴圈取樣：記為取樣缺失。 */
    @Test
    fun `a tick end without a loop sample while owned is a sample miss`() {
        val generation = acquire()
        loop(arrivalKnown = false)
        owner.onTickEnd(worldAdvanced = true)
        assertEquals(1L, owner.sampleMisses)
        owner.runRelease(generation)

        assertEquals(1L, result().server?.sampleMisses)
    }

    /** 指定世代的干擾不影響較新的世代；玩家加入等一般干擾記下原因。 */
    @Test
    fun `a generation scoped poison ignores newer generations`() {
        val old = acquire()
        owner.runRelease(old)
        val newer = acquire()
        owner.poison(old, "Stale")
        assertIs<TickLeaseState.Owned>(owner.state())

        owner.poison("Player joined")
        owner.runRelease(newer)
        assertEquals("Player joined", result().interference)
    }

    /** 回到原速的觀察只算改回提交之後、修訂號沒有再變時以基準排程的輪。 */
    @Test
    fun `baseline samples after the end count only until the restored value is superseded`() {
        val generation = acquire()
        owner.runRelease(generation)
        loop()
        assertEquals(1L, owner.baselineSamplesAfterEnd)

        control.external(BASELINE)
        loop()
        assertEquals(1L, owner.baselineSamplesAfterEnd)
    }

    /** 閘門關著時公布基準、開著時公布加速，每次改寫一個新序號；自己的改寫不算外部寫入，結束時照常改回。 */
    @Test
    fun `the gate publishes the baseline while closed and the fast interval while open`() {
        var closed = false
        val generation = gatedAcquire { closed }
        val first = assertIs<TickLeaseState.Owned>(owner.state())
        loop()
        assertEquals(first, owner.state(), "An unchanged gate publishes nothing")

        closed = true
        loop()
        val gated = assertIs<TickLeaseState.Owned>(owner.state())
        assertEquals(BASELINE, gated.intervalNanos)
        assertEquals(first.sequence + 1, gated.sequence)
        assertEquals(BASELINE, control.value)

        closed = false
        loop()
        val reopened = assertIs<TickLeaseState.Owned>(owner.state())
        assertEquals(FAST, reopened.intervalNanos)
        assertEquals(gated.sequence + 1, reopened.sequence)

        owner.close(generation)
        owner.runRelease(generation)
        assertEquals(TickLeaseOutcome.RESTORED, result().outcome)
        assertNull(result().interference)
        assertEquals(BASELINE, control.value)
    }

    /** 窗口跟著用戶端確認的最新序號；基準間隔的序號不算抵達與完成。 */
    @Test
    fun `the window follows the latest acknowledged fast sequence`() {
        var closed = false
        val generation = gatedAcquire { closed }
        owner.acknowledgeClient(generation, assertIs<TickLeaseState.Owned>(owner.state()).sequence)
        loop(arrivalKnown = false)
        loop()
        loop()
        assertEquals(1L, owner.liveCompleted)

        // 閘門關上之前已以加速間隔排定的刻仍是快刻（最多兩次抵達）；之後以基準間隔排定的刻不算。
        closed = true
        loop()
        loop()
        val atClose = owner.liveCompleted
        owner.acknowledgeClient(generation, assertIs<TickLeaseState.Owned>(owner.state()).sequence)
        loop()
        loop()
        assertEquals(atClose, owner.liveCompleted, "Baseline ticks are not accelerated")

        // 再開：新的序號在用戶端確認之後的第一次抵達開窗，之後的刻才算。
        closed = false
        loop()
        val reopened = assertIs<TickLeaseState.Owned>(owner.state()).sequence
        owner.acknowledgeClient(generation, reopened)
        loop()
        loop()
        assertTrue(owner.windowOpen(generation, reopened))
        loop()
        assertEquals(atClose + 1, owner.liveCompleted)
        owner.close(generation)
        owner.runRelease(generation)
    }

    /** 閘門改寫提交之後、公布之前要求結束：提交的改寫仍由殘留責任改回。 */
    @Test
    fun `a gate write committed before closing is still restored`() {
        var closed = false
        val generation = gatedAcquire { closed }
        closed = true
        control.duringWrite = { owner.close(generation) }
        loop()
        control.duringWrite = null
        assertIs<TickLeaseState.Closing>(owner.state())

        owner.runRelease(generation)
        assertEquals(TickLeaseOutcome.RESTORED, result().outcome)
        assertEquals(BASELINE, control.value)
        assertTrue(!owner.cleanupPending)
    }

    /** 閘門期間的外部寫入仍讓租約失效並保留外部的值；閘門判斷丟出例外也讓租約失效。 */
    @Test
    fun `external writes and gate failures poison a gated lease`() {
        var closed = true
        var generation = gatedAcquire { closed }
        loop()
        control.external(FAST * 2)
        owner.runRelease(generation)
        assertEquals(TickLeaseOutcome.EXTERNALLY_SUPERSEDED, result().outcome)
        assertEquals(FAST * 2, control.value)

        control.value = BASELINE
        closed = false
        generation = gatedAcquire { error("broken gate") }
        loop()
        assertIs<TickLeaseState.Closing>(owner.state())
        owner.runRelease(generation)
        assertEquals(TickLeaseOutcome.RESTORED, result().outcome)
        assertTrue(result().interference.orEmpty().startsWith("The gate failed"))
    }

    private fun gatedAcquire(gate: () -> Boolean): Long {
        val generation = assertNotNull(owner.register().generation)
        owner.runAcquire(generation, FAST, gate)
        return generation
    }

    /** 主迴圈的一輪：以目前租約的間隔（或基準）排程，刻結束時回報世界是否推進。 */
    private fun loop(arrivalKnown: Boolean = true, frozen: Boolean = false, worldAdvanced: Boolean = true) {
        owner.onLoopSample(scheduledIntervalNanos = control.value, arrivalKnown = arrivalKnown, frozen = frozen)
        owner.onTickEnd(worldAdvanced = worldAdvanced)
    }

    private companion object {
        const val BASELINE = 50_000_000L
        const val FAST = 5_000_000L
    }
}
