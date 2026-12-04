package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [TableOpeningPresentationOperationTracker] 的世代隔離與 fail-stop 測試。 */
class TableOpeningPresentationOperationTrackerTest {
    /** 舊工作失敗時不得清除新一批開局資料，重複失敗也不重複清理。 */
    @Test
    fun `failure cleanup runs once and only for the current generation`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val tableId = Uuid.random()
        val old = tracker.begin(tableId, matchId)
        val current = tracker.begin(tableId, matchId)
        var cleanupCount = 0

        tracker.fail(old, "dice", IllegalStateException()) { cleanupCount++ }
        assertEquals(0, cleanupCount)
        assertTrue(tracker.mayRun(current))
        tracker.fail(current, "dice", IllegalStateException()) { cleanupCount++ }
        tracker.fail(current, "deal", IllegalStateException()) { cleanupCount++ }

        assertEquals(1, cleanupCount)
    }

    /** 重開相同桌子不會讓上一個 session 的工作重新有效。 */
    @Test
    fun `session reset never reuses an old operation identity`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val tableId = Uuid.random()
        val old = tracker.begin(tableId, matchId)
        tracker.clearAll()
        val current = tracker.begin(tableId, matchId)

        assertFalse(tracker.mayRun(old))
        assertTrue(tracker.mayRun(current))
    }

    /** 同一捕捉窗口應讓後續開局 presentation 共用相同 ticket。 */
    @Test
    fun `test registering ticket remains available until registration finishes`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val tableId = Uuid.random()

        val ticket = tracker.begin(tableId, matchId)

        assertEquals(ticket, tracker.getRegisteringTicket(tableId, matchId))
        assertTrue(tracker.mayRun(ticket))
        tracker.finishRegistration(ticket)
        assertNull(tracker.getRegisteringTicket(tableId, matchId))
        assertTrue(tracker.mayRun(ticket))
    }

    /** 第一筆失敗應阻止同批後續工作，並保留原始 cause。 */
    @Test
    fun `test failure stops remaining work in same generation`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val ticket = tracker.begin(Uuid.random(), matchId)
        val cause = IllegalStateException("entity index failed")

        val failure = tracker.fail(ticket, "wall", cause)

        assertFalse(tracker.mayRun(ticket))
        assertEquals("wall", failure.stage)
        assertEquals(ticket, failure.ticket)
        assertSame(cause, failure.cause)
    }

    /** 新世代應使尚未執行的舊工作失效，但不繼承舊世代失敗。 */
    @Test
    fun `test new generation invalidates old work and starts healthy`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val tableId = Uuid.random()
        val oldTicket = tracker.begin(tableId, matchId)
        tracker.fail(oldTicket, "wall", IllegalStateException())

        val newTicket = tracker.begin(tableId, matchId)

        assertFalse(tracker.mayRun(oldTicket))
        assertTrue(tracker.mayRun(newTicket))
        assertEquals(oldTicket.generation + 1L, newTicket.generation)
    }

    /** 一桌失敗不得阻止另一桌的開局工作。 */
    @Test
    fun `test failure is isolated by table`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val failed = tracker.begin(Uuid.random(), matchId)
        val healthy = tracker.begin(Uuid.random(), matchId)

        tracker.fail(failed, "dice", IllegalStateException())

        assertFalse(tracker.mayRun(failed))
        assertTrue(tracker.mayRun(healthy))
    }

    /** 使單一桌子失效不得影響另一桌或之後建立的新世代。 */
    @Test
    fun `invalidate one table keeps other table and new generation isolated`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val invalidatedTable = Uuid.random()
        val otherTable = Uuid.random()
        val oldTicket = tracker.begin(invalidatedTable, matchId)
        val otherTicket = tracker.begin(otherTable, matchId)

        tracker.invalidate(invalidatedTable, matchId)
        val newTicket = tracker.begin(invalidatedTable, matchId)

        assertFalse(tracker.mayRun(oldTicket))
        assertTrue(tracker.mayRun(otherTicket))
        assertTrue(tracker.mayRun(newTicket))
        assertTrue(newTicket.generation > oldTicket.generation)
    }

    /** Session 清理後所有舊 ticket 均應失效。 */
    @Test
    fun `test clear all invalidates existing tickets`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val ticket = tracker.begin(Uuid.random(), matchId)

        tracker.clearAll()

        assertFalse(tracker.mayRun(ticket))
        assertIs<OpeningPresentationOperationException>(tracker.fail(ticket, "wall", IllegalStateException()))
    }

    /** 捕捉窗口只交給同一場的後續開局段。 */
    @Test
    fun `registering ticket is withheld from another match`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val tableId = Uuid.random()

        val ticket = tracker.begin(tableId, matchId)

        assertNull(tracker.getRegisteringTicket(tableId, Uuid.random()))
        assertEquals(ticket, tracker.getRegisteringTicket(tableId, matchId))
        assertEquals(ticket, tracker.latestTicket(tableId))
    }

    /** 指定場次的失效不影響別場的批次，不指定場次時不論哪一場都失效並關閉捕捉窗口。 */
    @Test
    fun `invalidate only touches the given match unless no match is given`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val tableId = Uuid.random()
        val ticket = tracker.begin(tableId, matchId)

        tracker.invalidate(tableId, Uuid.random())
        assertTrue(tracker.mayRun(ticket))
        assertEquals(ticket, tracker.getRegisteringTicket(tableId, matchId))

        tracker.invalidate(tableId, null)
        assertFalse(tracker.mayRun(ticket))
        assertNull(tracker.getRegisteringTicket(tableId, matchId))
    }

    /** 沒有牌牆註冊時，擲骰建立的批次由發牌沿用。擲骰在發牌註冊前失敗，發牌仍拿到同一批次而不再執行。 */
    @Test
    fun `stages without a wall share the batch the first stage begins`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val tableId = Uuid.random()
        val previous = tracker.begin(tableId, matchId)
        tracker.finishRegistration(previous)

        val dice = tracker.joinOrBegin(tableId, matchId)
        tracker.fail(dice, "dice", IllegalStateException())
        val deal = tracker.joinOrBegin(tableId, matchId)

        assertEquals(dice, deal)
        assertTrue(dice.generation > previous.generation)
        assertFalse(tracker.mayRun(deal))
        assertFalse(tracker.mayRun(previous))
    }

    /** 另一場仍開著的捕捉窗口不被沿用。 */
    @Test
    fun `join or begin does not join another match`() {
        val tracker = TableOpeningPresentationOperationTracker()
        val tableId = Uuid.random()
        val other = tracker.begin(tableId, Uuid.random())

        val ticket = tracker.joinOrBegin(tableId, matchId)

        assertEquals(matchId, ticket.matchId)
        assertFalse(tracker.mayRun(other))
        assertTrue(tracker.mayRun(ticket))
    }

    /** 測試批次共用的場次。 */
    private val matchId = Uuid.random()
}
