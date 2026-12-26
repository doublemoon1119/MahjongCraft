package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [SettlementPageConfirmations] 收集玩家看完一頁的測試。 */
class SettlementPageConfirmationsTest {
    private val confirmations = SettlementPageConfirmations()
    private val table = Uuid.random()
    private val panel = Uuid.random()
    private val first = Uuid.random()
    private val second = Uuid.random()

    /** 只有一位玩家時，看完就換頁。 */
    @Test
    fun `a single player moves on at once`() {
        confirmations.confirm(table, panel, page = 0, playerId = first)
        assertTrue(confirmations.isComplete(table, setOf(first)))
    }

    /** 每位玩家都看完才換頁，同一位重複點擊不算兩位。 */
    @Test
    fun `every player has to confirm the page`() {
        val required = setOf(first, second)
        repeat(2) { confirmations.confirm(table, panel, page = 0, playerId = first) }
        assertFalse(confirmations.isComplete(table, required))
        confirmations.confirm(table, panel, page = 0, playerId = second)
        assertTrue(confirmations.isComplete(table, required))
    }

    /** 換頁或換面板之後要重新看完。 */
    @Test
    fun `confirmations do not carry over to another page or panel`() {
        val required = setOf(first, second)
        confirmations.confirm(table, panel, page = 0, playerId = first)
        confirmations.confirm(table, panel, page = 1, playerId = second)
        assertFalse(confirmations.isComplete(table, required))
        confirmations.confirm(table, Uuid.random(), page = 1, playerId = first)
        assertFalse(confirmations.isComplete(table, required))
    }

    /** 各張桌子分開計算。 */
    @Test
    fun `tables are counted separately`() {
        val other = Uuid.random()
        confirmations.confirm(table, panel, page = 0, playerId = first)
        confirmations.confirm(other, panel, page = 0, playerId = second)
        assertFalse(confirmations.isComplete(table, setOf(first, second)))
        assertFalse(confirmations.isComplete(other, setOf(first, second)))
    }

    /** 還沒看完的玩家離線後，只等還在線上的玩家。所有人都離線時不換頁。 */
    @Test
    fun `players who left are not waited for`() {
        confirmations.confirm(table, panel, page = 0, playerId = first)
        assertFalse(confirmations.isComplete(table, setOf(first, second)))
        assertTrue(confirmations.isComplete(table, setOf(first)))
        assertFalse(confirmations.isComplete(table, emptySet()))
    }

    /** 還在等人的頁可以列出來，清除後不再保留。 */
    @Test
    fun `a forgotten table is no longer pending`() {
        confirmations.confirm(table, panel, page = 1, playerId = first)
        assertEquals(listOf(SettlementPageConfirmations.Pending(table, panel, page = 1)), confirmations.pending)
        confirmations.forget(table)
        assertEquals(emptyList(), confirmations.pending)
        assertFalse(confirmations.isComplete(table, setOf(first)))
    }
}
