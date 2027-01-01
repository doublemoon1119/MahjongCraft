package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CardBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RowStripe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout.Bounds
import net.minecraft.client.gui.Font
import net.minecraft.network.chat.Component

/**
 * 對局數據畫面各張卡片共用的繪製。範圍的 Y 座標以內容上界為 0，`offset` 為內容上界扣掉捲動偏移的 Y 座標。
 *
 * @property font 文字繪製器。
 */
internal class StatisticsCardDrawing(private val font: Font) {
    /**
     * 繪製卡片底色。
     *
     * @param context 繪製上下文。
     * @param bounds 卡片範圍。
     * @param offset 內容偏移。
     */
    fun card(context: GuiCanvas, bounds: Bounds, offset: Int) {
        fill(context, bounds, offset, hovered = false)
    }

    /**
     * 繪製可以點擊的卡片底色。
     *
     * @param context 繪製上下文。
     * @param bounds 卡片範圍。
     * @param offset 內容偏移。
     * @param hovered 游標是否停在可以點擊的部分。
     */
    fun clickableCard(context: GuiCanvas, bounds: Bounds, offset: Int, hovered: Boolean) {
        fill(context, bounds, offset, hovered)
    }

    /** 依游標是否停留填滿底色。 */
    private fun fill(context: GuiCanvas, bounds: Bounds, offset: Int, hovered: Boolean) {
        context.fillBackground(
            background = if (hovered) InterfaceBackground.CARD_HOVER else InterfaceBackground.CARD,
            left = bounds.x,
            top = offset + bounds.y,
            right = bounds.right,
            bottom = offset + bounds.bottom,
            color = if (hovered) CardBackground.NEUTRAL_HOVER_COLOR else CardBackground.NEUTRAL_COLOR,
        )
    }

    /**
     * 繪製卡片左上角的標題。
     *
     * @param context 繪製上下文。
     * @param card 卡片範圍。
     * @param offset 內容偏移。
     * @param text 標題。
     */
    fun heading(context: GuiCanvas, card: Bounds, offset: Int, text: Component) {
        val left = card.x + PlayerStatisticsLayout.CARD_PADDING
        context.drawString(font, text, left, offset + card.y + PlayerStatisticsLayout.CARD_PADDING, ScreenRendering.SECTION_TEXT_COLOR)
    }

    /**
     * 繪製分欄排列的一項：名稱靠左、數值靠右。
     *
     * @param context 繪製上下文。
     * @param card 所在的卡片。
     * @param bounds 這一項的範圍。
     * @param offset 內容偏移。
     * @param stripeRow 要先畫出隔列底色的列。不需要時為 null。
     * @param name 名稱。
     * @param value 數值。
     */
    fun cell(context: GuiCanvas, card: Bounds, bounds: Bounds, offset: Int, stripeRow: Int?, name: Component, value: Component) {
        stripeRow?.let { row ->
            RowStripe(
                left = card.x + STRIPE_INSET,
                top = offset + bounds.y,
                right = card.right - STRIPE_INSET,
                bottom = offset + bounds.bottom,
            ).renderIfStriped(context, row)
        }
        val textY = centeredTextY(bounds, offset)
        val valueLeft = bounds.right - font.width(value)
        context.drawString(font, fitClientText(font, name, valueLeft - COLUMN_GAP - bounds.x), bounds.x, textY, ScreenRendering.MUTED_TEXT_COLOR)
        context.drawString(font, value, valueLeft, textY, ScreenRendering.TEXT_COLOR)
    }

    /**
     * 讓文字在一列中垂直置中的 Y 座標。
     *
     * @param row 這一列的範圍。
     * @param offset 內容偏移。
     * @return 文字的 Y 座標。
     */
    fun centeredTextY(row: Bounds, offset: Int): Int = offset + row.y + (row.height - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2

    private companion object {
        /** 名稱與數值之間的最小距離。 */
        const val COLUMN_GAP = 6

        /** 隔列底色與卡片左右緣的距離。 */
        const val STRIPE_INSET = 2
    }
}
