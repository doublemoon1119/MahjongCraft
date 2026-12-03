package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.decision

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證預覽視窗記錄依開啟順序取捨，且只標記已關閉的那一個視窗。 */
class RuleDecisionPreviewWindowsTest {
    /** 關閉的預覽就是記錄中的預覽時，記錄不再有開著的預覽。 */
    @Test
    fun `closing the recorded preview forgets it`() {
        val windows = RuleDecisionPreviewWindows()
        val tableId = Uuid.random()
        val windowId = Uuid.random()

        windows.opened(tableId, windowId, windows.nextOpeningOrder())
        windows.closed(tableId, windowId)

        assertNull(windows.latest(tableId))
    }

    /** 讀到 A 之後另開並登記 B，再清理 A 時，記錄仍是 B。 */
    @Test
    fun `a late cleanup of an earlier preview keeps the newer one`() {
        val windows = RuleDecisionPreviewWindows()
        val tableId = Uuid.random()
        val first = Uuid.random()
        val second = Uuid.random()
        windows.opened(tableId, first, windows.nextOpeningOrder())
        val closing = requireNotNull(windows.latest(tableId))

        windows.opened(tableId, second, windows.nextOpeningOrder())
        windows.closed(tableId, closing)

        assertEquals(second, windows.latest(tableId))
    }

    /** A 先開啟、B 後開啟並先登記，A 最後才登記時，記錄仍是 B；B 關閉後 A 的遲到登記也不會出現。 */
    @Test
    fun `an earlier opening registered late does not replace a newer one`() {
        val windows = RuleDecisionPreviewWindows()
        val tableId = Uuid.random()
        val first = Uuid.random()
        val second = Uuid.random()
        val firstOrder = windows.nextOpeningOrder()
        val secondOrder = windows.nextOpeningOrder()

        windows.opened(tableId, second, secondOrder)
        windows.opened(tableId, first, firstOrder)
        assertEquals(second, windows.latest(tableId))

        windows.closed(tableId, second)
        windows.opened(tableId, first, firstOrder)
        assertNull(windows.latest(tableId))
    }
}
