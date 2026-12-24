package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui

import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.network.chat.Component

/**
 * 內容區左右兩側的換頁箭頭，沒有按鈕底色與外框。游標停留時變成白色，以鍵盤選到時另外畫出外框。
 *
 * @param x 可點擊範圍的左界。
 * @param y 可點擊範圍的上界。
 * @param width 可點擊範圍的寬度。
 * @param height 可點擊範圍的高度。
 * @param message 供旁白與提示框使用的文字。
 * @property icon 箭頭圖示。
 * @property action 按下時執行的動作。
 */
internal class PageArrowWidget(
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    message: Component,
    private val icon: PixelIcon,
    private val action: () -> Unit,
) : AbstractButton(x, y, width, height, message) {
    init {
        tooltip = Tooltip.create(message)
    }

    override fun onPress() = action()

    override fun renderWidget(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        PixelIcons.icon(
            context = context,
            icon = icon,
            x = x + (width - icon.width) / 2,
            y = y + (height - icon.height) / 2,
            color = if (isHoveredOrFocused) ACTIVE_COLOR else IDLE_COLOR,
        )
        if (isFocused) context.renderOutline(x, y, width, height, OUTLINE_COLOR)
    }

    override fun updateWidgetNarration(builder: NarrationElementOutput) = defaultButtonNarrationText(builder)

    private companion object {
        /** 游標停留或以鍵盤選到時的箭頭顏色。 */
        const val ACTIVE_COLOR = 0xFFFFFF

        /** 平常的箭頭顏色。 */
        const val IDLE_COLOR = 0xC8C8C8

        /** 以鍵盤選到時的外框顏色。 */
        const val OUTLINE_COLOR = 0xFFFFFFFF.toInt()
    }
}
