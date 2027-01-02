package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasEditBox
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import net.minecraft.client.gui.Font
import net.minecraft.network.chat.Component

/**
 * 保留原版輸入、游標與選取行為，並將短整數文字置中的文字輸入框。
 *
 * @property fieldTextRenderer 測量與繪製輸入文字的字型繪製器。
 * @param x 輸入框左界。
 * @param y 輸入框頂端。
 * @param width 輸入框寬度。
 * @param height 輸入框高度。
 * @param narration 供輔助朗讀使用的欄位名稱。
 */
internal class CenteredIntegerEditBox(
    private val fieldTextRenderer: Font,
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    narration: Component,
) : CanvasEditBox(fieldTextRenderer, x, y, width, height, narration) {
    init {
        setBordered(false)
    }

    override fun renderWidget(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        val originalX = x
        val originalY = y
        val originalWidth = width
        val originalHeight = height
        val borderColor = if (isFocused) 0xFFFFFFFF.toInt() else 0xFFA0A0A0.toInt()
        context.fill(originalX, y, originalX + originalWidth, y + height, borderColor)
        context.fill(originalX + 1, y + 1, originalX + originalWidth - 1, y + height - 1, 0xFF000000.toInt())

        val contentWidth = (originalWidth - 8).coerceAtLeast(1)
        val centeredPadding = ((contentWidth - fieldTextRenderer.width(value)) / 2).coerceAtLeast(0)
        try {
            x = originalX + 4 + centeredPadding
            y = originalY + (originalHeight - VANILLA_VISIBLE_TEXT_HEIGHT) / 2
            width = (contentWidth - centeredPadding * 2).coerceAtLeast(1)
            height = VANILLA_VISIBLE_TEXT_HEIGHT
            super.renderWidget(context, mouseX, mouseY, delta)
        } finally {
            x = originalX
            y = originalY
            width = originalWidth
            height = originalHeight
        }
    }

    private companion object {
        /** 原版 EditBox 有背景時用來計算文字基準線的可視字高。 */
        const val VANILLA_VISIBLE_TEXT_HEIGHT = 8
    }
}
