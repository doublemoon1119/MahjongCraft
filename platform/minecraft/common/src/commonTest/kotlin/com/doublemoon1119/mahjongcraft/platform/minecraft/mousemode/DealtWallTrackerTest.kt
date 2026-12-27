package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證牌牆什麼時候藏起來。 */
class DealtWallTrackerTest {
    /** 第一局的牌牆。 */
    private val first = List(3) { Uuid.random() }

    /** 下一局的牌牆，張數與第一局相同。 */
    private val second = List(3) { Uuid.random() }

    /** 發完牌才藏起牌牆，之後手牌還在移動時也不會再出現。 */
    @Test
    fun `the wall is hidden once every hand is dealt`() {
        val tracker = DealtWallTracker()
        tracker.update(first.toSet(), handsDealt = false)
        assertEquals(emptySet(), tracker.hiddenIds)
        tracker.update(first.toSet(), handsDealt = true)
        assertEquals(first.toSet(), tracker.hiddenIds)
        tracker.update(first.toSet(), handsDealt = false)
        assertEquals(first.toSet(), tracker.hiddenIds)
    }

    /** 摸走的牌馬上看得到。 */
    @Test
    fun `a drawn tile is shown at once`() {
        val tracker = DealtWallTracker()
        tracker.update(first.toSet(), handsDealt = true)
        tracker.update(first.drop(1).toSet(), handsDealt = false)
        assertEquals(first.drop(1).toSet(), tracker.hiddenIds)
    }

    /** 新的一局從砌牌牆開始顯示，上一局留下的牌牆不會在這時冒出來。 */
    @Test
    fun `the next round shows its new wall and keeps the old one hidden`() {
        val tracker = DealtWallTracker()
        tracker.update(first.toSet(), handsDealt = true)
        tracker.update(second.toSet(), handsDealt = false)
        assertEquals(first.toSet(), tracker.hiddenIds)
        tracker.update(second.toSet(), handsDealt = true)
        assertEquals(second.toSet(), tracker.hiddenIds)
    }

    /** 清除之後重新判斷。 */
    @Test
    fun `clearing shows everything`() {
        val tracker = DealtWallTracker()
        tracker.update(first.toSet(), handsDealt = true)
        tracker.clear()
        assertEquals(emptySet(), tracker.hiddenIds)
        tracker.update(first.toSet(), handsDealt = false)
        assertEquals(emptySet(), tracker.hiddenIds)
    }
}
