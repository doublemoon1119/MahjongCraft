package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證鏡頭在牌桌、演出與結算之間的順序。 */
class MouseModeStageTrackerTest {
    /** 被測試的對象。 */
    private val tracker = MouseModeStageTracker()

    /** 平時看著牌桌。 */
    @Test
    fun `the table is shown while nothing plays`() {
        assertEquals(MouseModeStage.TABLE, tracker.update(showcase = false, settlement = false))
    }

    /** 演出與結算之間的空檔留在演出，接著直接移到結算，最後回到牌桌。 */
    @Test
    fun `the camera goes from the showcase to the settlement without returning to the table`() {
        assertEquals(MouseModeStage.SHOWCASE, tracker.update(showcase = true, settlement = false))
        repeat(10) { assertEquals(MouseModeStage.SHOWCASE, tracker.update(showcase = false, settlement = false)) }
        assertEquals(MouseModeStage.SETTLEMENT, tracker.update(showcase = false, settlement = true))
        repeat(10) { assertEquals(MouseModeStage.SETTLEMENT, tracker.update(showcase = false, settlement = false)) }
        assertEquals(MouseModeStage.TABLE, tracker.update(showcase = false, settlement = false))
    }

    /** 兩者同時存在時先看演出。 */
    @Test
    fun `the showcase comes before the settlement`() {
        assertEquals(MouseModeStage.SHOWCASE, tracker.update(showcase = true, settlement = true))
    }
}
