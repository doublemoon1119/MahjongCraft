package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證滑鼠模式各個 HUD 的位置。 */
class MouseModeHudLayoutTest {
    /** 比例以可移動的範圍計算，任何位置都在畫面內。 */
    @Test
    fun `positions follow the settings and stay on the screen`() {
        val config = MouseModeHudLayoutConfig(playerLeftX = 0.0, playerLeftY = 0.5, playerRightX = 1.0, playerRightY = 1.0)

        assertEquals(ScreenRectangle(0, 120, 100, 30), layout(config).place(MouseModeHudElement.PLAYER_LEFT, 100, 30))
        assertEquals(ScreenRectangle(380, 240, 100, 30), layout(config).place(MouseModeHudElement.PLAYER_RIGHT, 100, 30))
    }

    /** 與已經放好的東西重疊時往下讓開，下方放不下時留在原位。 */
    @Test
    fun `boxes move below what is already there`() {
        val config = MouseModeHudLayoutConfig(playerLeftX = 0.0, playerLeftY = 0.5)

        /** 已經有這個範圍時，左邊那一家的上界。 */
        fun topBeside(occupied: ScreenRectangle) = layout(config).place(MouseModeHudElement.PLAYER_LEFT, 100, 30, listOf(occupied)).top()

        assertEquals(144, topBeside(ScreenRectangle(0, 0, 80, 140)))
        assertEquals(120, topBeside(ScreenRectangle(200, 0, 80, 140)))
        assertEquals(120, topBeside(ScreenRectangle(0, 100, 80, 160)))
    }

    /** 可以往上讓開時，下方放不下就移到上方，上方也放不下時留在原位。 */
    @Test
    fun `boxes may move above what is already there`() {
        val config = MouseModeHudLayoutConfig(playerLeftX = 0.0, playerLeftY = 0.5)

        /** 已經有這個範圍時，左邊那一家的上界。 */
        fun topBeside(occupied: ScreenRectangle) = layout(config).place(MouseModeHudElement.PLAYER_LEFT, 100, 30, listOf(occupied), movesUp = true).top()

        assertEquals(144, topBeside(ScreenRectangle(0, 0, 80, 140)))
        assertEquals(66, topBeside(ScreenRectangle(0, 100, 80, 160)))
        assertEquals(120, topBeside(ScreenRectangle(0, 20, 80, 240)))
    }

    /** 按鈕由右往左排，跳過在最右邊，全部在手牌上方。 */
    @Test
    fun `buttons line up from the right with skip at the end`() {
        val actions = layout().actions(widths = listOf(80, 60), skipWidth = 44, hand = handAt(200))
        val skip = checkNotNull(actions.skip) { "Expected a skip button" }

        assertEquals(HAND_RIGHT, skip.right())
        assertEquals(DRAWN_LEFT, actions.countdown.left())
        assertEquals(listOf(80, 60), actions.buttons.map { it.width() })
        assertEquals(skip.left() - MouseModeHudLayout.GAP, actions.buttons[1].right())
        assertEquals(actions.buttons[1].left() - MouseModeHudLayout.GAP, actions.buttons[0].right())
        assertTrue((actions.buttons + skip).all { it.bottom() <= 200 })
    }

    /** 手牌右邊放不下倒數時往左移，不超出畫面。 */
    @Test
    fun `the countdown stays on the screen beside a wide hand`() {
        val hand = handAt(200)
        val actions = layout().actions(widths = listOf(80), skipWidth = 44, hand = hand.copy(drawnLeft = 440))

        assertEquals(480, actions.countdown.right())
        assertTrue(actions.buttons.none { overlaps(it, actions.countdown) })
    }

    /** 調整過位置時使用設定的位置，不再對齊手牌。 */
    @Test
    fun `moved buttons stay where the player put them`() {
        val config = MouseModeHudLayoutConfig(actionsX = 0.0, actionsY = 0.2, countdownX = 0.0, countdownY = 0.0)
        val actions = layout(config).actions(widths = listOf(80), skipWidth = 44, hand = handAt(200))

        assertEquals(MouseModeHudLayout.ACTIONS_WIDTH, checkNotNull(actions.skip).right())
        assertEquals(ScreenRectangle(0, 0, MouseModeHudLayout.COUNTDOWN_WIDTH, MouseModeHudLayout.COUNTDOWN_HEIGHT), actions.countdown)
    }

    /** 一列放不下時往上加一列，不超出畫面也不蓋住倒數。 */
    @Test
    fun `many buttons continue on the row above`() {
        val actions = layout().actions(widths = List(8) { 90 }, skipWidth = 44, hand = handAt(200))

        assertTrue(actions.buttons.map { it.top() }.distinct().size > 1)
        assertTrue(actions.buttons.all { it.left() >= 0 && it.top() >= 0 })
        actions.buttons.forEach { button -> assertTrue(!overlaps(button, actions.countdown), "Button $button covers the countdown") }
    }

    /** 按鈕拖到小畫面的最上方時，多列按鈕往下移，彼此不重疊也不超出畫面。 */
    @Test
    fun `many buttons at the top of a small window never overlap`() {
        val config = MouseModeHudLayoutConfig(actionsY = 0.0)
        val actions = MouseModeHudLayout(screenWidth = 320, screenHeight = 240, config = config).actions(widths = List(8) { 90 }, skipWidth = 44, hand = handAt(180))
        val areas = actions.buttons + checkNotNull(actions.skip) { "Expected a skip button" }

        assertEquals(9, areas.size)
        areas.forEachIndexed { index, area ->
            assertTrue(area.left() >= 0 && area.top() >= 0 && area.bottom() <= 180, "Button $area leaves its area")
            areas.drop(index + 1).forEach { other -> assertTrue(!overlaps(area, other), "$area covers $other") }
        }
    }

    /** 上方只差一點就放得下時，只往下移到剛好放得下，不超出上緣。 */
    @Test
    fun `two rows move down just enough to stay on the screen`() {
        val config = MouseModeHudLayoutConfig(actionsY = 0.05, countdownY = 1.0)
        val actions = MouseModeHudLayout(screenWidth = 320, screenHeight = 240, config = config).actions(widths = List(4) { 90 }, skipWidth = null, hand = handAt(88))

        assertEquals(listOf(0, MouseModeHudLayout.ACTION_HEIGHT + MouseModeHudLayout.GAP), actions.buttons.map { it.top() }.distinct().sorted())
    }

    /** 倒數的位置與按鈕多寡無關，不和按鈕或手牌重疊。 */
    @Test
    fun `the countdown stays in place`() {
        listOf(null, 230, 200, 120).forEach { handTop ->
            val without = layout().actions(widths = emptyList(), skipWidth = null, hand = handTop?.let(::handAt))
            val with = layout().actions(widths = listOf(80, 60), skipWidth = 44, hand = handTop?.let(::handAt))

            assertEquals(without.countdown, with.countdown)
            (with.buttons + listOfNotNull(with.skip)).forEach { assertTrue(!overlaps(with.countdown, it), "Button $it covers the countdown") }
            assertTrue(with.countdown.bottom() <= (handTop ?: 270))
        }
    }

    /** 手牌分析在按鈕上方，右側對齊手牌的右側。沒有按鈕時高度不變，按鈕排成兩列或有說明文字時往上讓開。 */
    @Test
    fun `the hand analysis sits above the buttons`() {
        fun place(widths: List<Int>, textHeight: Int? = null) = layout().let { layout ->
            val actions = layout.actions(widths, skipWidth = 44, hand = handAt(200))
            layout.analysis(150, 60, handAt(200), actions, textHeight?.let { layout.texts(actions, width = 100, height = it) })
        }

        val single = place(listOf(80, 60))
        assertEquals(HAND_RIGHT, single.right())
        assertEquals(layout().actions(listOf(80, 60), skipWidth = 44, hand = handAt(200)).row.top() - MouseModeHudLayout.GAP, single.bottom())
        assertEquals(single, place(emptyList()))
        assertTrue(place(List(8) { 90 }).bottom() < single.bottom())
        assertTrue(place(listOf(80), textHeight = 22).bottom() < single.bottom())
    }

    /** 手牌分析很寬時往左延伸，不超出畫面左側。 */
    @Test
    fun `a wide hand analysis stays on the screen`() {
        val area = layout().analysis(340, 60, handAt(200), layout().actions(emptyList(), skipWidth = null, hand = handAt(200)), texts = null)

        assertEquals(0, area.left())
    }

    /** 調整過位置的手牌分析留在設定的地方，只有擋住按鈕或手牌時才往上讓開。 */
    @Test
    fun `a moved hand analysis only gives way to the buttons and the hand`() {
        val actions = layout().actions(widths = listOf(80, 60), skipWidth = 44, hand = handAt(200))
        val free = layout(MouseModeHudLayoutConfig(handAnalysisX = 0.0, handAnalysisY = 0.1)).analysis(100, 60, handAt(200), actions, texts = null)
        val blocked = layout(MouseModeHudLayoutConfig(handAnalysisX = 0.5, handAnalysisY = 1.0)).analysis(100, 60, handAt(200), actions, texts = null)

        assertEquals(ScreenRectangle(0, 21, 100, 60), free)
        assertEquals(actions.row.top() - MouseModeHudLayout.GAP, blocked.bottom())
    }

    /** 按鈕拖到畫面最上方時，和它重疊的手牌分析改放在下方。 */
    @Test
    fun `the hand analysis goes below buttons at the top`() {
        val layout = layout(MouseModeHudLayoutConfig(actionsX = 0.0, actionsY = 0.0, handAnalysisX = 0.0, handAnalysisY = 0.0))
        val actions = layout.actions(widths = listOf(180), skipWidth = 44, hand = handAt(200))

        assertEquals(ScreenRectangle(0, MouseModeHudLayout.ACTION_HEIGHT + MouseModeHudLayout.GAP, 100, 60), layout.analysis(100, 60, handAt(200), actions, texts = null))
    }

    /** 比按鈕列還寬的說明文字，也不和旁邊的手牌分析重疊。 */
    @Test
    fun `the hand analysis avoids long text`() {
        val layout = layout(MouseModeHudLayoutConfig(handAnalysisX = 0.0, handAnalysisY = 0.5))
        val actions = layout.actions(widths = listOf(80), skipWidth = 44, hand = handAt(200))
        val texts = layout.texts(actions, width = 280, height = 22)

        assertTrue(!overlaps(texts, layout.analysis(100, 60, handAt(200), actions, texts)))
    }

    /** 兩個範圍是否重疊。 */
    private fun overlaps(first: ScreenRectangle, second: ScreenRectangle): Boolean = first.left() < second.right() && first.right() > second.left() && first.top() < second.bottom() && first.bottom() > second.top()

    /** 上緣在指定高度的手牌。 */
    private fun handAt(top: Int) = MouseModeHandArea(top = top, right = HAND_RIGHT, drawnLeft = DRAWN_LEFT)

    /** 480 × 270 畫面的版面。 */
    private fun layout(config: MouseModeHudLayoutConfig = MouseModeHudLayoutConfig()) = MouseModeHudLayout(screenWidth = 480, screenHeight = 270, config = config)

    private companion object {
        /** 最右邊那張立牌的右側。 */
        const val HAND_RIGHT: Int = 300

        /** 摸牌位置的左側。 */
        const val DRAWN_LEFT: Int = 312
    }
}
