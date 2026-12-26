package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** 驗證編輯畫面配置時全部 HUD 的範圍。 */
class MouseModeHudAreasTest {
    /** 每一個 HUD 都有範圍，預設的位置互不重疊，也不蓋住手牌。 */
    @Test
    fun `every element is shown without overlaps`() {
        val areas = areas()

        assertEquals(MouseModeHudElement.entries.toSet(), areas.keys)
        val all = areas.entries.toList()
        all.forEachIndexed { index, (element, area) ->
            all.drop(index + 1).forEach { (other, otherArea) -> assertFalse(area.overlaps(otherArea), "$element must not cover $other") }
        }
        listOf(MouseModeHudElement.ACTIONS, MouseModeHudElement.COUNTDOWN, MouseModeHudElement.HAND_ANALYSIS).forEach {
            assertEquals(true, areas.getValue(it).bottom() <= HAND.top, "$it must stay above the hand")
        }
    }

    /** 已經顯示的資訊使用它在畫面上的範圍。 */
    @Test
    fun `information already on the screen keeps its area`() {
        val shown = ScreenRectangle(200, 60, 90, 30)

        assertEquals(shown, areas(shown = mapOf(MouseModeHudElement.PLAYER_LEFT to shown)).getValue(MouseModeHudElement.PLAYER_LEFT))
    }

    /** 移動過的 HUD 使用設定的位置，不再跟著手牌。 */
    @Test
    fun `a moved element uses its own position`() {
        val config = MouseModeHudLayoutConfig().withPosition(MouseModeHudElement.COUNTDOWN, x = 0.5, y = 0.25)
        val area = areas(config).getValue(MouseModeHudElement.COUNTDOWN)

        assertEquals((WIDTH - MouseModeHudLayout.COUNTDOWN_WIDTH) / 2, area.left())
        assertEquals((HEIGHT - MouseModeHudLayout.COUNTDOWN_HEIGHT) / 4, area.top())
    }

    /** 計算每一個 HUD 的範圍。 */
    private fun areas(
        config: MouseModeHudLayoutConfig = MouseModeHudLayoutConfig(),
        shown: Map<MouseModeHudElement, ScreenRectangle> = emptyMap(),
    ): Map<MouseModeHudElement, ScreenRectangle> = MouseModeHudAreas.of(
        layout = MouseModeHudLayout(WIDTH, HEIGHT, config),
        hand = HAND,
        shown = shown,
        sizeOf = { 90 to 30 },
    )

    /** 兩個範圍是否重疊。 */
    private fun ScreenRectangle.overlaps(other: ScreenRectangle): Boolean = left() < other.right() && right() > other.left() && top() < other.bottom() && bottom() > other.top()

    private companion object {
        /** 畫面寬度。 */
        const val WIDTH = 640

        /** 畫面高度。 */
        const val HEIGHT = 360

        /** 移到鏡頭前面的手牌。 */
        val HAND = MouseModeHandArea(top = 268, right = 500, drawnLeft = 522)
    }
}
