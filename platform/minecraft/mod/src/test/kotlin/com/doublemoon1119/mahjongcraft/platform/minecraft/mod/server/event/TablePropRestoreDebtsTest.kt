package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [TablePropRestoreDebts] 的還清、保留、失敗重試與放棄測試。 */
class TablePropRestoreDebtsTest {
    /** 測試使用的桌子。 */
    private val tableId = Uuid.random()

    /** 保留的結果不還清，之後完成的重擺才還清；沒有欠重擺的桌子不受結果影響。 */
    @Test
    fun `a pending restore keeps the debt until a restore settles it`() {
        val debts = TablePropRestoreDebts()
        debts.owe(tableId)

        assertFalse(debts.record(tableId, TablePropRestoreOutcome.Pending))
        assertEquals(listOf(tableId), debts.owedTables())
        assertFalse(debts.record(tableId, TablePropRestoreOutcome.Settled))
        assertFalse(debts.hasDebt())
        assertFalse(debts.record(tableId, TablePropRestoreOutcome.Failed))
    }

    /** 等待範圍載入時保留債務、不要求重試也不計入失敗次數。 */
    @Test
    fun `waiting for the area keeps the debt without spending retries`() {
        val debts = TablePropRestoreDebts()
        debts.owe(tableId)

        val waiting = List(10) { debts.record(tableId, TablePropRestoreOutcome.WaitingForArea) }
        val failed = List(5) { debts.record(tableId, TablePropRestoreOutcome.Failed) }

        assertEquals(List(10) { false }, waiting)
        assertEquals(listOf(true, true, true, true, false), failed)
    }

    /** 失敗時要求重試，達到上限就放棄；再欠一次時重新計算。 */
    @Test
    fun `failed restores are retried up to the limit`() {
        val debts = TablePropRestoreDebts()
        debts.owe(tableId)

        val retries = List(5) { debts.record(tableId, TablePropRestoreOutcome.Failed) }

        assertEquals(listOf(true, true, true, true, false), retries)
        assertFalse(debts.hasDebt())
        debts.owe(tableId)
        assertTrue(debts.record(tableId, TablePropRestoreOutcome.Failed))
    }

    /** 桌中央仍被預約時的失敗不計入次數也不重試；預約釋放之後的失敗仍有完整的重試次數。 */
    @Test
    fun `failures while the center is reserved keep the debt without spending retries`() {
        val debts = TablePropRestoreDebts()
        debts.owe(tableId)

        val reserved = List(10) { debts.record(tableId, TablePropRestoreOutcome.Failed, centerReserved = true) }
        val released = List(5) { debts.record(tableId, TablePropRestoreOutcome.Failed, centerReserved = false) }

        assertEquals(List(10) { false }, reserved)
        assertEquals(listOf(true, true, true, true, false), released)
        assertFalse(debts.hasDebt())
    }

    /** 已欠的桌子再欠一次不重設失敗次數；清空後沒有債務。 */
    @Test
    fun `owing again keeps the failure count and clearing drops every debt`() {
        val debts = TablePropRestoreDebts()
        debts.owe(tableId)
        repeat(4) { debts.record(tableId, TablePropRestoreOutcome.Failed) }
        debts.owe(tableId)

        assertFalse(debts.record(tableId, TablePropRestoreOutcome.Failed))
        debts.owe(tableId)
        debts.clear()
        assertFalse(debts.hasDebt())
    }
}
