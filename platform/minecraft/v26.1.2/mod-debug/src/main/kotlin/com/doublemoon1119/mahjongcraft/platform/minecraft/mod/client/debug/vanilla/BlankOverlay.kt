package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Overlay

/** 什麼都不畫的載入覆蓋層，讓擷取的測試步驟驗證畫了覆蓋層的幀不會被擷取。 */
internal class BlankOverlay : Overlay() {
    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) = Unit

    override fun isPauseScreen(): Boolean = false
}
