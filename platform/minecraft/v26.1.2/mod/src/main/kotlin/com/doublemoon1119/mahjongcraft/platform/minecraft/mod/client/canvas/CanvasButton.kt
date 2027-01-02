package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.input.InputWithModifiers
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/**
 * 外觀完全自己繪製的按鈕的基底，以 [GuiCanvas] 繪製。
 *
 * @param x 左界。
 * @param y 上界。
 * @param width 寬度。
 * @param height 高度。
 * @param message 按鈕的文字。
 */
internal abstract class CanvasButton(x: Int, y: Int, width: Int, height: Int, message: Component) : AbstractButton(x, y, width, height, message) {
    /**
     * 畫出按鈕。
     *
     * @param context 繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     */
    protected abstract fun renderWidget(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float)

    /** 按下按鈕，包含以鍵盤按下。 */
    protected abstract fun press()

    /** 以滑鼠點擊按鈕時，在 [press] 之前呼叫。 */
    protected open fun beforeMousePress() = Unit

    /**
     * 是否接受在這個位置的點擊。範圍外的位置一律不接受。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @return 接受時為 true。
     */
    protected open fun acceptsPointer(mouseX: Double, mouseY: Double): Boolean = true

    final override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean = acceptsPointer(event.x(), event.y()) && super.mouseClicked(event, doubleClick)

    final override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, a: Float) = renderWidget(GuiCanvas(graphics), mouseX, mouseY, a)

    final override fun onPress(input: InputWithModifiers) = press()

    final override fun onClick(event: MouseButtonEvent, doubleClick: Boolean) {
        beforeMousePress()
        super.onClick(event, doubleClick)
    }
}
