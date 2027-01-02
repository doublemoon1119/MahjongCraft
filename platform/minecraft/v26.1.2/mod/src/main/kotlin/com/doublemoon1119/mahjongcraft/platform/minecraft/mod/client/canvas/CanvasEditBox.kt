package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component

/**
 * 文字輸入框的基底，以 [GuiCanvas] 繪製。
 *
 * @param font 字型。
 * @param x 左界。
 * @param y 上界。
 * @param width 寬度。
 * @param height 高度。
 * @param narration 供輔助朗讀使用的名稱。
 */
internal abstract class CanvasEditBox(font: Font, x: Int, y: Int, width: Int, height: Int, narration: Component) : EditBox(font, x, y, width, height, narration) {
    /**
     * 畫出輸入框。預設畫原版輸入框。
     *
     * @param context 繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     */
    protected open fun renderWidget(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) = super.extractWidgetRenderState(context.graphics, mouseX, mouseY, delta)

    final override fun extractWidgetRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) = renderWidget(GuiCanvas(graphics), mouseX, mouseY, a)
}
