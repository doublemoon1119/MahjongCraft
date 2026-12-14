package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * 整個畫面填滿單一顏色的除錯畫面，讓擷取的測試步驟從像素判斷畫的是哪一個畫面。
 *
 * @property color 顏色（ARGB）。
 */
internal class AutotestSolidScreen(val color: Int) : Screen(Component.literal("Autotest solid screen")) {
    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        graphics.fill(0, 0, width, height, color)
    }

    override fun isPauseScreen(): Boolean = false
}
