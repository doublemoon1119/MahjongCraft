package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/**
 * 不是按鈕的元件的基底，以 [GuiCanvas] 繪製。
 *
 * @param x 左界。
 * @param y 上界。
 * @param width 寬度。
 * @param height 高度。
 * @param message 元件的文字。
 */
internal abstract class CanvasWidget(x: Int, y: Int, width: Int, height: Int, message: Component) : AbstractWidget(x, y, width, height, message) {
    /**
     * 畫出元件。
     *
     * @param context 繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     */
    protected abstract fun renderWidget(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float)

    /**
     * 是否接受在這個位置的點擊。範圍外的位置一律不接受。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @return 接受時為 true。
     */
    protected open fun acceptsPointer(mouseX: Double, mouseY: Double): Boolean = true

    final override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean = acceptsPointer(event.x(), event.y()) && super.mouseClicked(event, doubleClick)

    final override fun extractWidgetRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) = renderWidget(GuiCanvas(graphics), mouseX, mouseY, a)
}
