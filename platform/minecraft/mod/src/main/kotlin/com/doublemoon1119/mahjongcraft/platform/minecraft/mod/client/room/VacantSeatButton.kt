package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CardBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.PixelIcon
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.PixelIcons
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * 房主在空位上看到的卡片，整張都是按鈕。
 *
 * - 大小與底色和成員卡片相同，文字和成員名稱在同一個高度，加號在文字上方置中。
 * - 游標停留或以鍵盤選到時換成停留的底色並加上白色外框。
 * - 文字上方放不下加號時只畫文字。
 *
 * @param x 卡片底色左界。
 * @param y 卡片底色上界。
 * @param width 卡片底色寬度。
 * @param height 卡片底色高度。
 * @property labelTop 文字上界。
 * @param message 按鈕文字。
 * @param onPress 按下時執行的動作。
 */
internal class VacantSeatButton(
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    private val labelTop: Int,
    message: Component,
    onPress: OnPress,
) : MahjongButton(x, y, width, height, message, onPress, DEFAULT_NARRATION) {
    override fun renderContents(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        val highlighted = isHoveredOrFocused
        context.fillBackground(
            background = if (highlighted) InterfaceBackground.CARD_HOVER else InterfaceBackground.CARD,
            left = x,
            top = y,
            right = x + width,
            bottom = y + height,
            color = if (highlighted) CardBackground.HOVER_COLOR else CardBackground.COLOR,
        )
        val color = if (highlighted) HIGHLIGHTED_COLOR else COLOR
        val icon = PixelIcon.PLUS
        val space = labelTop - y - icon.height
        if (space >= ICON_MARGIN * 2) {
            PixelIcons.icon(context = context, icon = icon, x = x + (width - icon.width) / 2, y = y + space / 2, color = color)
        }
        val font = Minecraft.getInstance().font
        context.drawCenteredString(font, fitClientText(font, message, width - TEXT_MARGIN * 2), x + width / 2, labelTop, color)
        if (highlighted) context.renderOutline(x, y, width, height, OUTLINE_COLOR)
    }

    /** 卡片的顏色與留白。 */
    private companion object {
        /** 加號與文字的顏色。 */
        const val COLOR: Int = 0xC8C8C8

        /** 停留或選到時加號與文字的顏色。 */
        const val HIGHLIGHTED_COLOR: Int = 0xFFFFFF

        /** 停留或選到時的外框 ARGB 顏色。 */
        const val OUTLINE_COLOR: Int = 0xFFFFFFFF.toInt()

        /** 加號上下至少保留的距離。 */
        const val ICON_MARGIN: Int = 4

        /** 文字與卡片左右緣的距離。 */
        const val TEXT_MARGIN: Int = 3
    }
}
