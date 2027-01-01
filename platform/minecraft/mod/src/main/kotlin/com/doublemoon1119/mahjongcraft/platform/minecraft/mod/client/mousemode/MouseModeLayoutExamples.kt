package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import net.minecraft.client.gui.navigation.ScreenRectangle

/** 編輯畫面配置時，代替目前沒有顯示的 HUD 的範例內容，由設定畫面提供。 */
interface MouseModeLayoutExamples {
    /**
     * 範例內容的大小。
     *
     * @param element HUD。
     * @param screenWidth 畫面寬度。
     * @param screenHeight 畫面高度。
     * @return 寬度與高度。
     */
    fun size(element: MouseModeHudElement, screenWidth: Int, screenHeight: Int): Pair<Int, Int>

    /**
     * 畫出範例內容。
     *
     * @param context 本幀繪製環境。
     * @param element HUD。
     * @param area HUD 的範圍，大小與 [size] 相同。
     */
    fun render(context: GuiCanvas, element: MouseModeHudElement, area: ScreenRectangle)
}
