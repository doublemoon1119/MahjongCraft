package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.clickNow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressNow
import net.minecraft.network.chat.Component
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證頁籤列的捲動與選擇。 */
class ScrollingTabsTest {
    private val tabs = ScrollingTabs { count, scroll -> TabStripLayout(left = 10, width = 200, top = 5, tabCount = count, scroll = scroll) }
    private val labels = List(TAB_COUNT) { Component.literal("tab $it") }

    @Test
    fun `the selected tab is revealed when created and after a selection`() {
        val selections = mutableListOf<Int>()
        val created = tabs.create(labels, selectedIndex = TAB_COUNT - 1, onSelect = selections::add)
        assertEquals(RIGHT, created.last().x + created.last().width)

        created.first().pressNow()
        assertEquals(listOf(0), selections)
        assertEquals(LEFT, tabs.create(labels, selectedIndex = 0, onSelect = selections::add).first().x)
    }

    @Test
    fun `creating the tabs again keeps the scroll position`() {
        tabs.create(labels, selectedIndex = 0) {}
        assertTrue(tabs.mouseScrolled(TAB_COUNT, LEFT + 1.0, TOP + 1.0, amount = -1.0))
        val scrolled = tabs.strip(TAB_COUNT).effectiveScroll
        assertTrue(scrolled > 0)

        tabs.create(labels, selectedIndex = 0) {}
        assertEquals(scrolled, tabs.strip(TAB_COUNT).effectiveScroll)
        tabs.revealSelectedNext()
        tabs.create(labels, selectedIndex = 0) {}
        assertEquals(0, tabs.strip(TAB_COUNT).effectiveScroll)
    }

    @Test
    fun `the wheel moves the shown tabs only over a strip that overflows`() {
        val created = tabs.create(labels, selectedIndex = 0) {}
        assertFalse(tabs.mouseScrolled(TAB_COUNT, LEFT + 1.0, TOP + 100.0, amount = -1.0))
        assertFalse(tabs.mouseScrolled(1, LEFT + 1.0, TOP + 1.0, amount = -1.0))
        assertEquals(LEFT, created.first().x)

        tabs.mouseScrolled(TAB_COUNT, LEFT + 1.0, TOP + 1.0, amount = -1.0)
        assertEquals(LEFT, created[1].x)
    }

    @Test
    fun `a tab that takes the keyboard focus is revealed`() {
        val created = tabs.create(labels, selectedIndex = 0) {}
        created.last().isFocused = true
        assertEquals(RIGHT, created.last().x + created.last().width)
    }

    @Test
    fun `clicking a partly hidden tab that is already selected keeps the scroll position`() {
        val created = tabs.create(labels, selectedIndex = 0) {}
        tabs.mouseScrolled(TAB_COUNT, LEFT + 1.0, TOP + 1.0, amount = -1.0)
        val before = created.first().x

        created.first().clickNow(LEFT + 1.0, TOP + 1.0)
        created.first().isFocused = true
        assertEquals(before, created.first().x)

        created.first().isFocused = false
        created.first().isFocused = true
        assertEquals(LEFT, created.first().x)
    }

    private companion object {
        const val TAB_COUNT = 8
        const val LEFT = 10
        const val RIGHT = 210
        const val TOP = 5
    }
}
