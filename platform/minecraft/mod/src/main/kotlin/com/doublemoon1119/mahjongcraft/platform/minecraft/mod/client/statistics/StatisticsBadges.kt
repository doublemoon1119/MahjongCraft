package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.PixelIcons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.wrapDescription
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.drawAdvancementFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.decodeItem
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.decodeText
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadge
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.HolderLookup
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/**
 * 繪製玩家卡片中的徽章：原版進度的外框與圖示、釘選的標記，以及「+N」或收合按鈕。
 *
 * @property font 文字繪製器。
 * @property registries 還原圖示物品與文字使用的登記表內容。
 */
internal class StatisticsBadges(private val font: Font, private val registries: HolderLookup.Provider) {
    /** 已經還原的徽章。 */
    private val decoded = mutableMapOf<StatisticsBadge, Decoded>()

    /**
     * 繪製目前顯示的徽章。
     *
     * @param context 繪製上下文。
     * @param row 徽章的排列。
     * @param offset 內容上界扣掉捲動偏移的 Y 座標。
     * @param state 畫面目前的內容。
     * @param pointerX 游標水平座標。
     * @param pointerY 游標垂直座標。
     */
    fun render(context: GuiGraphics, row: StatisticsBadgeRow, offset: Int, state: PlayerStatisticsState, pointerX: Int, pointerY: Int) {
        state.badges.take(row.shownCount).forEachIndexed { index, badge ->
            val bounds = row.badge(index)
            drawAdvancementFrame(context, badge.kind, bounds.x, offset + bounds.y)
            context.renderItem(decode(badge).icon, bounds.x + ICON_INSET, offset + bounds.y + ICON_INSET)
            if (badge.id in state.pinnedBadgeIds) renderPin(context, right = bounds.right, top = offset + bounds.y)
        }
        val toggle = row.toggle ?: return
        val color = if (toggle.contains(pointerX.toDouble(), (pointerY - offset).toDouble())) ScreenRendering.TEXT_COLOR else ScreenRendering.MUTED_TEXT_COLOR
        val center = offset + toggle.y + toggle.height / 2
        if (row.expanded) {
            PixelIcons.arrow(
                context = context,
                x = toggle.x + (toggle.width - PixelIcons.ARROW_WIDTH) / 2,
                y = center - PixelIcons.ARROW_HEIGHT / 2,
                pointsUp = true,
                color = color,
            )
        } else {
            context.drawCenteredString(font, "+${row.hiddenCount}", toggle.x + toggle.width / 2, center - font.lineHeight / 2, color)
        }
    }

    /**
     * 游標所指徽章或按鈕的說明。
     *
     * @param row 徽章的排列。
     * @param state 畫面目前的內容。
     * @param pointerX 游標水平座標。
     * @param pointerY 游標垂直座標，以內容上界為 0。
     * @return 說明的每一行。游標不在徽章或按鈕上時為 null。
     */
    fun tooltip(row: StatisticsBadgeRow, state: PlayerStatisticsState, pointerX: Int, pointerY: Int): List<Component>? {
        val x = pointerX.toDouble()
        val y = pointerY.toDouble()
        if (row.toggle?.contains(x, y) == true) return if (row.expanded) listOf(hint(MinecraftStatisticsScreenKeys.BADGES_COLLAPSE)) else hiddenTooltip(row, state.badges)
        val badge = row.badgeAt(x, y)?.let(state.badges::getOrNull) ?: return null
        val content = decode(badge)
        return buildList {
            add(content.title)
            font.wrapDescription(content.description, DESCRIPTION_WIDTH).forEach { add(Component.literal(it.string).withStyle(ChatFormatting.GRAY)) }
            badge.earnedAtEpochMillis?.let { add(Component.translatable(MinecraftStatisticsScreenKeys.BADGE_EARNED, PlayerStatisticsText.date(it)).withStyle(ChatFormatting.GRAY)) }
            if (state.canPinBadges) add(hint(if (badge.id in state.pinnedBadgeIds) MinecraftStatisticsScreenKeys.BADGE_UNPIN else MinecraftStatisticsScreenKeys.BADGE_PIN))
        }
    }

    /** 「+N」的說明：沒有顯示的徽章名稱，太多時只列出前面幾個。 */
    private fun hiddenTooltip(row: StatisticsBadgeRow, badges: List<StatisticsBadge>): List<Component> = buildList {
        val hidden = badges.drop(row.shownCount)
        add(more(hidden.size))
        hidden.take(LISTED_COUNT).forEach { add(decode(it).title.copy().withStyle(ChatFormatting.GRAY)) }
        if (hidden.size > LISTED_COUNT) add(more(hidden.size - LISTED_COUNT).withStyle(ChatFormatting.GRAY))
        add(hint(MinecraftStatisticsScreenKeys.BADGES_EXPAND))
    }

    /** 還有 [count] 個徽章的文字。 */
    private fun more(count: Int) = Component.translatable(MinecraftStatisticsScreenKeys.BADGES_MORE, count)

    /** 可以做的操作的提示。 */
    private fun hint(key: String): Component = Component.translatable(key).withStyle(ChatFormatting.YELLOW)

    /** 在徽章右上角畫紅色圖釘，蓋在圖示物品上。 */
    private fun renderPin(context: GuiGraphics, right: Int, top: Int) {
        val left = right - PIN_ROWS.maxOf { it.length }
        context.pose().pushPose()
        context.pose().translate(0f, 0f, PIN_Z)
        PIN_ROWS.forEachIndexed { row, pixels ->
            pixels.forEachIndexed { column, pixel ->
                PIN_COLORS[pixel]?.let { color -> context.fill(left + column, top + row, left + column + 1, top + row + 1, color) }
            }
        }
        context.pose().popPose()
    }

    /** 還原徽章的文字與圖示。 */
    private fun decode(badge: StatisticsBadge): Decoded = decoded.getOrPut(badge) {
        Decoded(title = decodeText(badge.title, registries), description = decodeText(badge.description, registries), icon = decodeItem(badge.icon, registries))
    }

    /**
     * 可以繪製的徽章。
     *
     * @property title 名稱。
     * @property description 說明。
     * @property icon 圖示物品。
     */
    private class Decoded(val title: Component, val description: Component, val icon: ItemStack)

    private companion object {
        /** 圖示物品與外框的距離。 */
        const val ICON_INSET = 5

        /** 說明換行的寬度。 */
        const val DESCRIPTION_WIDTH = 200

        /** 「+N」的說明最多列出的名稱數。 */
        const val LISTED_COUNT = 10

        /** 圖釘的深度，在物品之上、下拉清單之下。 */
        const val PIN_Z = 200f

        /** 圖釘的像素。 */
        val PIN_ROWS = listOf(
            "#######",
            "#rlrrd#",
            "##rrd##",
            "#rrrrd#",
            "#######",
            "  #g#  ",
            "  #g#  ",
            "   #   ",
        )

        /** 圖釘像素的顏色。 */
        val PIN_COLORS = mapOf(
            '#' to 0xFF1A0A0A.toInt(),
            'r' to 0xFFE03A3A.toInt(),
            'l' to 0xFFFF9A9A.toInt(),
            'd' to 0xFFA01E1E.toInt(),
            'g' to 0xFFC8C8C8.toInt(),
        )
    }
}
