package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Overlay

/** 什麼都不畫的載入覆蓋層，讓擷取的測試步驟驗證畫了覆蓋層的幀不會被擷取。 */
internal class AutotestBlankOverlay : Overlay() {
    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) = Unit

    override fun isPauseScreen(): Boolean = false
}
