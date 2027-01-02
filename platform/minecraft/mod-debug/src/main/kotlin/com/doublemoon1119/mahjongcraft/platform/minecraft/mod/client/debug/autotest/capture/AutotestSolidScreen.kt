package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.InputScreen
import net.minecraft.network.chat.Component

/**
 * 整個畫面填滿單一顏色的除錯畫面，讓擷取的測試步驟從像素判斷畫的是哪一個畫面。
 *
 * @property color 顏色（ARGB）。
 */
internal class AutotestSolidScreen(val color: Int) : InputScreen(Component.literal("Autotest solid screen")) {
    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        context.fill(0, 0, width, height, color)
    }

    override fun isPauseScreen(): Boolean = false
}
