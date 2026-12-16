package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawPublication
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.StorePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [DebugDrawAttempts] 的綁定、故障與觀察只屬於綁定的那一個演出。 */
class DebugDrawAttemptsTest {
    /** 牌桌。 */
    private val tableId = Uuid.random()

    /** 發出忙碌標記的追蹤器。 */
    private val tracker = TablePresentationBusyTracker(StorePresentationMatchLookup(AuthoritativeStateStore()), TableLocationRegistry()).apply { markSeeded() }

    /** 受測物件。 */
    private val attempts = DebugDrawAttempts(tracker)

    /** 等待的流局身分。 */
    private val key = DebugDrawAttemptKey(tableId = tableId, loadGeneration = 3, matchId = Uuid.random(), openingGeneration = 2, roundSerial = 5)

    /**
     * 一個流局演出。
     *
     * @param roundSerial 局。
     * @return 演出，每次呼叫都是新的物件。
     */
    private fun publication(roundSerial: Int = key.roundSerial) = ExhaustiveDrawPublication(
        tableId = tableId,
        matchId = key.matchId,
        openingGeneration = key.openingGeneration,
        roundSerial = roundSerial,
        loadGeneration = key.loadGeneration,
    )

    /** 第一個身分相同的演出綁定嘗試；之後身分相同的記為重複，身分不同的另外記下，都不取代綁定。 */
    @Test
    fun `the first matching publication binds and later ones are recorded`() {
        val attempt = attempts.arm(key)
        val other = publication(roundSerial = key.roundSerial + 1)
        attempts.exhaustiveDrawScheduled(other)
        val bound = publication()
        attempts.exhaustiveDrawScheduled(bound)
        val duplicate = publication()
        attempts.exhaustiveDrawScheduled(duplicate)
        attempts.exhaustiveDrawStarted(duplicate)
        attempts.exhaustiveDrawFinished(duplicate, ExhaustiveDrawOutcome.Refused)

        val observation = attempts.observe(attempt)
        assertSame(bound, observation.bound)
        assertEquals(listOf(duplicate), observation.duplicates)
        assertEquals(listOf(other), observation.others)
        assertFalse(observation.started, "Only the bound publication reports its start")
        assertNull(observation.outcome, "Only the bound publication reports its outcome")

        attempts.exhaustiveDrawStarted(bound)
        val outcome = ExhaustiveDrawOutcome.Skipped(stale = true, currentRoundSerial = key.roundSerial + 1)
        attempts.exhaustiveDrawFinished(bound, outcome)
        val duplicateAfter = publication()
        attempts.exhaustiveDrawScheduled(duplicateAfter)
        val finished = attempts.observe(attempt)
        assertTrue(finished.started)
        assertEquals(outcome, finished.outcome)
        assertEquals(listOf(duplicate, duplicateAfter), finished.duplicates, "A duplicate after the outcome is still recorded")
    }

    /** 不擷取票據與準備故障只對綁定的演出生效，故障只觸發一次，每次準備都計數。 */
    @Test
    fun `capture suppression and the fault apply only to the bound publication`() {
        val attempt = attempts.arm(key, suppressCapture = true, preparationFault = true)
        val other = publication(roundSerial = key.roundSerial + 1)
        attempts.exhaustiveDrawScheduled(other)
        assertFalse(attempts.suppressesExhaustiveDrawCapture(other))
        attempts.beforeExhaustiveDrawPreparation(other)

        val bound = publication()
        attempts.exhaustiveDrawScheduled(bound)
        assertTrue(attempts.suppressesExhaustiveDrawCapture(bound))
        val fault = assertFailsWith<IllegalStateException> { attempts.beforeExhaustiveDrawPreparation(bound) }
        assertEquals(DebugDrawAttempts.PREPARATION_FAULT_MESSAGE, fault.message)
        attempts.beforeExhaustiveDrawPreparation(bound)

        val observation = attempts.observe(attempt)
        assertTrue(observation.captureSuppressed)
        assertTrue(observation.preparationFaultFired)
        assertEquals(2, observation.preparations)
    }

    /** 本體結束時記下桌子尚未完成的忙碌標記。 */
    @Test
    fun `the body end records the pending leases`() {
        val attempt = attempts.arm(key)
        val bound = publication()
        attempts.exhaustiveDrawScheduled(bound)
        val lease = tracker.beginPending(tableId, key.matchId, "publishExhaustiveDrawSettlement")
        attempts.exhaustiveDrawBodyEnded(bound)
        lease.complete()

        assertEquals(listOf("publishExhaustiveDrawSettlement"), attempts.observe(attempt).bodyEndPendingOperations)
    }

    /** 建立演出之前的例外記到桌子的嘗試，只記第一個，也算一次結果。 */
    @Test
    fun `a failure before the publication is built is recorded once`() {
        val attempt = attempts.arm(key)
        val first = IllegalStateException("first")
        attempts.exhaustiveDrawPublicationFailed(tableId, first)
        attempts.exhaustiveDrawPublicationFailed(tableId, IllegalStateException("second"))

        assertSame(first, attempts.observe(attempt).publicationFailure)
    }

    /** 一張桌子同時只有一次嘗試；結束之後的演出不記到它，晚結束舊嘗試不影響新嘗試。 */
    @Test
    fun `a closed attempt stops recording and does not close a later one`() {
        val first = attempts.arm(key)
        assertFailsWith<IllegalStateException> { attempts.arm(key) }
        attempts.close(first)
        attempts.exhaustiveDrawScheduled(publication())
        assertNull(attempts.observe(first).bound)

        val second = attempts.arm(key)
        attempts.close(first)
        val bound = publication()
        attempts.exhaustiveDrawScheduled(bound)
        assertSame(bound, attempts.observe(second).bound)
    }

    /** 結束並觀察時拿到結束當下的紀錄，包括結果之後才到的重複與身分不同的演出；之後的演出不再記下，觀察標記為已結束。 */
    @Test
    fun `closing returns the final evidence and stops recording`() {
        val attempt = attempts.arm(key)
        val bound = publication()
        attempts.exhaustiveDrawScheduled(bound)
        attempts.exhaustiveDrawFinished(bound, ExhaustiveDrawOutcome.NotStarted)
        val duplicate = publication()
        attempts.exhaustiveDrawScheduled(duplicate)
        val other = publication(roundSerial = key.roundSerial + 1)
        attempts.exhaustiveDrawScheduled(other)

        val sealed = attempts.closeAndObserve(attempt)
        assertFalse(sealed.closed)
        assertEquals(listOf(duplicate), sealed.duplicates)
        assertEquals(listOf(other), sealed.others)

        attempts.exhaustiveDrawScheduled(publication())
        val after = attempts.observe(attempt)
        assertTrue(after.closed)
        assertEquals(listOf(duplicate), after.duplicates)
    }

    /** 牌桌清掉之後嘗試觀察為已結束，綁定的演出之後的結果不再記到它。 */
    @Test
    fun `a cleared table closes its attempt`() {
        val attempt = attempts.arm(key)
        val bound = publication()
        attempts.exhaustiveDrawScheduled(bound)
        attempts.clear(tableId)
        attempts.exhaustiveDrawFinished(bound, ExhaustiveDrawOutcome.NotStarted)

        val observation = attempts.observe(attempt)
        assertTrue(observation.closed)
        assertNull(observation.outcome)
    }

    /** 清掉桌子時嘗試結束，之後的演出不再記到它。 */
    @Test
    fun `clearing a table ends its attempt`() {
        val attempt = attempts.arm(key)
        attempts.clear(tableId)

        attempts.exhaustiveDrawScheduled(publication())
        assertNull(attempts.observe(attempt).bound)
    }
}
