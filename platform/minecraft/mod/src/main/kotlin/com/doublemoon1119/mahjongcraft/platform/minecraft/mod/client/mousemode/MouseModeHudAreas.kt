package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import net.minecraft.client.gui.navigation.ScreenRectangle

/** 編輯畫面配置時，全部 HUD 同時顯示的範圍。 */
internal object MouseModeHudAreas {
    /** 由先到後放置的資訊。後放的遇到先放的時讓開，與打牌時相同。 */
    private val INFORMATION = listOf(
        MouseModeHudElement.ROUND_INFO,
        MouseModeHudElement.AUTOMATIC_CONTROL,
        MouseModeHudElement.PLAYER_SELF,
        MouseModeHudElement.PLAYER_RIGHT,
        MouseModeHudElement.PLAYER_ACROSS,
        MouseModeHudElement.PLAYER_LEFT,
    )

    /**
     * 計算每一個 HUD 的範圍。
     *
     * 操作按鈕的範圍是整列按鈕保留的寬度，按鈕靠右對齊。
     *
     * @param layout 依玩家設定計算位置。
     * @param hand 移到鏡頭前面的手牌。沒有移動手牌時為 null。
     * @param shown 已經顯示在畫面上的資訊的範圍，直接使用。
     * @param sizeOf 其他 HUD 的寬度與高度。
     * @param actions 操作按鈕與倒數的位置，預設為一整列按鈕。
     * @return 每一個 HUD 的範圍。
     */
    fun of(
        layout: MouseModeHudLayout,
        hand: MouseModeHandArea?,
        shown: Map<MouseModeHudElement, ScreenRectangle>,
        sizeOf: (MouseModeHudElement) -> Pair<Int, Int>,
        actions: MouseModeActionLayout = layout.actions(widths = emptyList(), skipWidth = null, hand = hand).let { it.copy(buttons = listOf(it.row)) },
    ): Map<MouseModeHudElement, ScreenRectangle> {
        val areas = shown.toMutableMap()
        INFORMATION.filter { it !in shown }.forEach { element ->
            val (width, height) = sizeOf(element)
            areas[element] = layout.place(element, width, height, areas.values.toList())
        }
        areas[MouseModeHudElement.ACTIONS] = actions.row
        areas[MouseModeHudElement.COUNTDOWN] = actions.countdown
        val (width, height) = sizeOf(MouseModeHudElement.HAND_ANALYSIS)
        areas[MouseModeHudElement.HAND_ANALYSIS] = layout.analysis(
            width = width,
            height = height,
            hand = hand,
            actions = actions,
            texts = null,
        )
        // 設定按鈕畫在最上面，與別的 HUD 重疊時也找得到。
        val (buttonWidth, buttonHeight) = sizeOf(MouseModeHudElement.SETTINGS_BUTTON)
        areas[MouseModeHudElement.SETTINGS_BUTTON] = layout.place(MouseModeHudElement.SETTINGS_BUTTON, buttonWidth, buttonHeight)
        return areas
    }
}
