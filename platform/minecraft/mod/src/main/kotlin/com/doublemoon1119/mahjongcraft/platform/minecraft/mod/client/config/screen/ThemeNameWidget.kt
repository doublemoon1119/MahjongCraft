package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.MarqueeState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.MarqueeText
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.ComponentPath
import net.minecraft.client.gui.narration.NarratedElementType
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.gui.navigation.FocusNavigationEvent
import net.minecraft.network.chat.Component

/**
 * 換主題的左右按鈕之間的文字：主題名稱，下方是第幾個主題。只供觀看，不能點擊，也不會被鍵盤選到。
 *
 * 名稱放不下時截斷，游標停留時以跑馬燈顯示全文。
 *
 * @param x 左界。
 * @param y 上界。
 * @param width 寬度。
 * @param height 高度。
 */
internal class ThemeNameWidget(
    x: Int,
    y: Int,
    width: Int,
    height: Int,
) : CanvasWidget(x, y, width, height, Component.empty()) {
    /** 第幾個主題與主題總數，例如「2/3」。 */
    var position: String = ""

    /** 名稱的跑馬燈進度。 */
    private val marquee = MarqueeState()

    override fun renderWidget(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        val font = Minecraft.getInstance().font
        MarqueeText.draw(
            context = context,
            textRenderer = font,
            text = message,
            left = x,
            width = width,
            y = y + 1,
            color = ScreenRendering.TEXT_COLOR,
            state = marquee,
            subject = message.string.takeIf { isHovered },
            centered = true,
        )
        context.drawCenteredString(font, position, x + width / 2, y + height - font.lineHeight, ScreenRendering.MUTED_TEXT_COLOR)
    }

    override fun acceptsPointer(mouseX: Double, mouseY: Double): Boolean = false

    override fun nextFocusPath(event: FocusNavigationEvent): ComponentPath? = null

    override fun updateWidgetNarration(builder: NarrationElementOutput) = builder.add(NarratedElementType.TITLE, message)
}
