package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [TablePropRestoreDebts] 的還清、保留、失敗重試、放棄與依場次退休測試。 */
class TablePropRestoreDebtsTest {
    /** 測試使用的桌子。 */
    private val tableId = Uuid.random()

    /** 欠債的場次。 */
    private val matchId = Uuid.random()

    /** 保留的結果不還清，之後完成的重擺才還清；沒有欠重擺的桌子不受結果影響。 */
    @Test
    fun `a pending restore keeps the debt until a restore settles it`() {
        val debts = TablePropRestoreDebts()
        debts.owe(tableId, matchId)

        assertFalse(debts.record(tableId, matchId, TablePropRestoreOutcome.Pending))
        assertEquals(listOf(TablePropRestoreDebt(tableId, matchId)), debts.owedDebts())
        assertFalse(debts.record(tableId, matchId, TablePropRestoreOutcome.Settled))
        assertFalse(debts.hasDebt())
        assertFalse(debts.record(tableId, matchId, TablePropRestoreOutcome.Failed))
    }

    /** 桌子欠任何一場重擺時才算欠債，還清之後不算；別張桌子的債務不影響。 */
    @Test
    fun `a table owes a repaint until every debt of it is settled`() {
        val debts = TablePropRestoreDebts()
        val otherTable = Uuid.random()
        debts.owe(tableId, matchId)
        debts.owe(otherTable, Uuid.random())

        assertTrue(debts.owes(tableId))
        debts.record(tableId, matchId, TablePropRestoreOutcome.Settled)
        assertFalse(debts.owes(tableId))
        assertTrue(debts.owes(otherTable))
    }

    /** 等待範圍載入時保留債務、不要求重試也不計入失敗次數。 */
    @Test
    fun `waiting for the area keeps the debt without spending retries`() {
        val debts = TablePropRestoreDebts()
        debts.owe(tableId, matchId)

        val waiting = List(10) { debts.record(tableId, matchId, TablePropRestoreOutcome.WaitingForArea) }
        val failed = List(5) { debts.record(tableId, matchId, TablePropRestoreOutcome.Failed) }

        assertEquals(List(10) { false }, waiting)
        assertEquals(listOf(true, true, true, true, false), failed)
    }

    /** 失敗時要求重試，達到上限就放棄；再欠一次時重新計算。 */
    @Test
    fun `failed restores are retried up to the limit`() {
        val debts = TablePropRestoreDebts()
        debts.owe(tableId, matchId)

        val retries = List(5) { debts.record(tableId, matchId, TablePropRestoreOutcome.Failed) }

        assertEquals(listOf(true, true, true, true, false), retries)
        assertFalse(debts.hasDebt())
        debts.owe(tableId, matchId)
        assertTrue(debts.record(tableId, matchId, TablePropRestoreOutcome.Failed))
    }

    /** 桌中央仍被預約時的失敗不計入次數也不重試；預約釋放之後的失敗仍有完整的重試次數。 */
    @Test
    fun `failures while the center is reserved keep the debt without spending retries`() {
        val debts = TablePropRestoreDebts()
        debts.owe(tableId, matchId)

        val reserved = List(10) { debts.record(tableId, matchId, TablePropRestoreOutcome.Failed, centerReserved = true) }
        val released = List(5) { debts.record(tableId, matchId, TablePropRestoreOutcome.Failed, centerReserved = false) }

        assertEquals(List(10) { false }, reserved)
        assertEquals(listOf(true, true, true, true, false), released)
        assertFalse(debts.hasDebt())
    }

    /**
     * 最後一份預約釋放後的債務待重擺，直到還清、退休或桌中央又被預約；等待範圍載入與還要重試的失敗都保留待重擺。
     * 沒有欠這一場重擺時標記不做事。
     */
    @Test
    fun `a released debt stays due until it is settled or reserved again`() {
        val debts = TablePropRestoreDebts()
        val due = listOf(TablePropRestoreDebt(tableId, matchId))
        debts.markRepaintDue(tableId, matchId)
        assertEquals(emptyList(), debts.dueRepaints())

        debts.owe(tableId, matchId)
        assertEquals(emptyList(), debts.dueRepaints(), "An active reservation is not due")
        debts.markRepaintDue(tableId, matchId)
        debts.record(tableId, matchId, TablePropRestoreOutcome.WaitingForArea)
        debts.record(tableId, matchId, TablePropRestoreOutcome.Failed)
        assertEquals(due, debts.dueRepaints())

        debts.owe(tableId, matchId)
        assertEquals(emptyList(), debts.dueRepaints(), "Reserving the center again waits for its release")
        debts.markRepaintDue(tableId, matchId)
        debts.record(tableId, matchId, TablePropRestoreOutcome.Pending)
        assertEquals(emptyList(), debts.dueRepaints(), "A restore that finds the center reserved waits for that release")

        debts.markRepaintDue(tableId, matchId)
        debts.record(tableId, matchId, TablePropRestoreOutcome.Settled)
        assertEquals(emptyList(), debts.dueRepaints())
        assertFalse(debts.hasDebt())

        debts.owe(tableId, matchId)
        debts.markRepaintDue(tableId, matchId)
        debts.retireStale(tableId, currentMatchId = Uuid.random())
        assertEquals(emptyList(), debts.dueRepaints())
    }

    /** 已欠的桌子再欠一次不重設失敗次數；清空後沒有債務。 */
    @Test
    fun `owing again keeps the failure count and clearing drops every debt`() {
        val debts = TablePropRestoreDebts()
        debts.owe(tableId, matchId)
        repeat(4) { debts.record(tableId, matchId, TablePropRestoreOutcome.Failed) }
        debts.owe(tableId, matchId)

        assertFalse(debts.record(tableId, matchId, TablePropRestoreOutcome.Failed))
        debts.owe(tableId, matchId)
        debts.clear()
        assertFalse(debts.hasDebt())
    }

    /** 債務依場次分開：別場的重擺不結清它，過時場次的債務退休，桌子位置刪除時全部還清。 */
    @Test
    fun `debts are kept per match`() {
        val debts = TablePropRestoreDebts()
        val next = Uuid.random()
        val otherTable = Uuid.random()
        debts.owe(tableId, matchId)
        debts.owe(tableId, next)
        debts.owe(otherTable, matchId)

        assertFalse(debts.record(tableId, next, TablePropRestoreOutcome.Settled))
        assertEquals(listOf(TablePropRestoreDebt(tableId, matchId), TablePropRestoreDebt(otherTable, matchId)), debts.owedDebts())

        debts.owe(tableId, next)
        debts.retireStale(tableId, next)
        assertEquals(listOf(TablePropRestoreDebt(otherTable, matchId), TablePropRestoreDebt(tableId, next)), debts.owedDebts())
        debts.retireStale(tableId, currentMatchId = null)
        assertEquals(listOf(TablePropRestoreDebt(otherTable, matchId)), debts.owedDebts())

        debts.owe(tableId, matchId)
        assertFalse(debts.record(tableId, matchId, TablePropRestoreOutcome.Stale))
        debts.settleTable(otherTable)
        assertFalse(debts.hasDebt())
    }
}
