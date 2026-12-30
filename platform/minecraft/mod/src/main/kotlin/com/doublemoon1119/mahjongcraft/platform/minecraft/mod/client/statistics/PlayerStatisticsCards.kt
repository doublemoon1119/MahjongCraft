package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDomain
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CardBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RowStripe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout.Bounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsItemDisplayRegistry
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import kotlin.math.abs
import kotlin.uuid.Uuid

/**
 * 繪製對局數據畫面的各張卡片。
 *
 * @property font 文字繪製器。
 * @property portraits 玩家頭像的繪製。
 * @property itemDisplays 規則登記的統計項目的名稱與格式。
 */
internal class PlayerStatisticsCards(
    private val font: Font,
    private val portraits: PlayerPortraitRenderer,
    private val itemDisplays: PlayerStatisticsItemDisplayRegistry,
) {
    /**
     * 詳細資訊的各個項目：自摸率，接著是規則登記且有顯示名稱的項目。
     *
     * @param statistics 對局數據。
     * @return 依顯示順序排列的項目。
     */
    fun details(statistics: PlayerStatisticsDto): List<Entry> = buildList {
        add(
            element = Entry(
                nameKey = MinecraftStatisticsScreenKeys.SELF_DRAW_RATE,
                value = PlayerStatisticsText.percent(statistics.toDomain().selfDrawRate),
                tooltipKey = MinecraftStatisticsScreenKeys.SELF_DRAW_RATE_TOOLTIP,
                count = Count(statistics.selfDrawnRoundCount.toLong(), statistics.wonRoundCount.toLong()),
            ),
        )
        statistics.items.forEach { item ->
            val display = itemDisplays.find(item.itemId) ?: return@forEach
            add(
                element = Entry(
                    nameKey = display.nameKey,
                    value = PlayerStatisticsText.item(item, display.fractionDigits),
                    tooltipKey = display.tooltipKey,
                    count = if (item.isShare) Count(item.total, item.base) else null,
                ),
            )
        }
    }

    /**
     * 三個主要數字。
     *
     * @param statistics 對局數據。
     * @return 由左到右的數字。
     */
    private fun headlines(statistics: PlayerStatistics): List<Entry> = listOf(
        Entry(
            nameKey = MinecraftStatisticsScreenKeys.AVERAGE_RANK,
            value = PlayerStatisticsText.averageRank(statistics.averageRank),
            tooltipKey = MinecraftStatisticsScreenKeys.AVERAGE_RANK_TOOLTIP,
            color = AVERAGE_RANK_COLOR,
        ),
        Entry(
            nameKey = MinecraftStatisticsScreenKeys.WIN_RATE,
            value = PlayerStatisticsText.percent(statistics.winRate),
            tooltipKey = MinecraftStatisticsScreenKeys.WIN_RATE_TOOLTIP,
            count = Count(statistics.wonRoundCount.toLong(), statistics.roundCount.toLong()),
            color = WIN_RATE_COLOR,
        ),
        Entry(
            nameKey = MinecraftStatisticsScreenKeys.DEAL_IN_RATE,
            value = PlayerStatisticsText.percent(statistics.dealInRate),
            tooltipKey = MinecraftStatisticsScreenKeys.DEAL_IN_RATE_TOOLTIP,
            count = Count(statistics.dealtInRoundCount.toLong(), statistics.roundCount.toLong()),
            color = DEAL_IN_RATE_COLOR,
        ),
    )

    /**
     * 繪製玩家卡片：頭像、放大的名稱與對局數。
     *
     * @param context 繪製上下文。
     * @param layout 目前版面。
     * @param offset 內容上界扣掉捲動偏移的 Y 座標。
     * @param playerId 玩家。
     * @param name 玩家名稱。
     * @param detail 名稱下方的文字。沒有時為 null。
     * @param note 名稱下方靠右的說明。沒有時為 null。
     */
    fun renderPlayer(context: GuiGraphics, layout: PlayerStatisticsLayout, offset: Int, playerId: Uuid, name: Component, detail: Component?, note: Component?) {
        val card = layout.player
        renderCard(context, card, offset)
        val top = offset + card.y
        val faceInset = (PlayerStatisticsLayout.PLAYER_HEIGHT - PlayerStatisticsLayout.FACE_SIZE) / 2
        portraits.renderGui(
            playerId = playerId,
            isAi = false,
            context = context,
            x = card.x + PlayerStatisticsLayout.CARD_PADDING,
            y = top + faceInset,
            size = PlayerStatisticsLayout.FACE_SIZE,
        )
        val textLeft = card.x + PlayerStatisticsLayout.CARD_PADDING * 2 + PlayerStatisticsLayout.FACE_SIZE
        val textWidth = layout.playerTextRight - textLeft
        renderScaled(context, fitClientText(font, name, (textWidth / NAME_SCALE).toInt()), textLeft, top + faceInset, NAME_SCALE, ScreenRendering.TEXT_COLOR)
        val detailTop = top + faceInset + PlayerStatisticsLayout.FACE_SIZE - FormScreenLayout.VISIBLE_TEXT_HEIGHT
        detail?.let { context.drawString(font, fitClientText(font, it, textWidth), textLeft, detailTop, ScreenRendering.MUTED_TEXT_COLOR) }
        note?.let {
            val noteWidth = (textWidth - (detail?.let(font::width) ?: 0) - COLUMN_GAP).coerceAtLeast(0)
            val text = fitClientText(font, it, noteWidth)
            context.drawString(font, text, layout.playerTextRight - font.width(text), detailTop, ScreenRendering.MUTED_TEXT_COLOR)
        }
    }

    /**
     * 繪製主要數字、名次比例、最近名次與詳細資訊。
     *
     * @param context 繪製上下文。
     * @param layout 目前版面。
     * @param offset 內容上界扣掉捲動偏移的 Y 座標。
     * @param statistics 對局數據。
     */
    fun renderStatistics(context: GuiGraphics, layout: PlayerStatisticsLayout, offset: Int, statistics: PlayerStatisticsDto) {
        val totals = statistics.toDomain()
        renderHeadlines(context, layout, offset, totals)
        renderRanks(context, layout, offset, totals)
        renderRecentRanks(context, layout, offset, totals)
        renderDetails(context, layout, offset, details(statistics))
    }

    /**
     * 游標所指數字的說明。
     *
     * @param layout 目前版面。
     * @param statistics 對局數據。
     * @param pointerX 游標水平座標。
     * @param pointerY 游標垂直座標，以內容上界為 0。
     * @return 說明的每一行。游標不在數字上時為 null。
     */
    fun tooltip(layout: PlayerStatisticsLayout, statistics: PlayerStatisticsDto, pointerX: Int, pointerY: Int): List<Component>? {
        val entry = headlines(statistics.toDomain()).withIndex().firstOrNull { (index, _) -> layout.headline(index).contains(pointerX, pointerY) }?.value
            ?: details(statistics).withIndex().firstOrNull { (index, _) -> layout.detail(index).contains(pointerX, pointerY) }?.value
            ?: return null
        return buildList {
            add(Component.translatable(entry.nameKey))
            Component.translatable(entry.tooltipKey).string.lines().forEach { add(Component.literal(it).withStyle(ChatFormatting.GRAY)) }
            entry.count?.takeIf { it.base > 0L }?.let { add(Component.literal("${it.total} / ${it.base}")) }
        }
    }

    /** 繪製卡片底色。 */
    private fun renderCard(context: GuiGraphics, bounds: Bounds, offset: Int) {
        context.fillBackground(
            background = InterfaceBackground.CARD,
            left = bounds.x,
            top = offset + bounds.y,
            right = bounds.right,
            bottom = offset + bounds.bottom,
            color = CardBackground.NEUTRAL_COLOR,
        )
    }

    /** 繪製三個放大的數字與下方的名稱。 */
    private fun renderHeadlines(context: GuiGraphics, layout: PlayerStatisticsLayout, offset: Int, statistics: PlayerStatistics) {
        renderCard(context, layout.headline, offset)
        headlines(statistics).forEachIndexed { index, entry ->
            val bounds = layout.headline(index)
            val center = bounds.x + bounds.width / 2
            val valueWidth = (font.width(entry.value) * VALUE_SCALE).toInt()
            val top = offset + bounds.y + PlayerStatisticsLayout.CARD_PADDING
            renderScaled(context, Component.literal(entry.value), center - valueWidth / 2, top, VALUE_SCALE, entry.color)
            val nameTop = offset + bounds.bottom - PlayerStatisticsLayout.CARD_PADDING - FormScreenLayout.VISIBLE_TEXT_HEIGHT
            context.drawCenteredString(font, fitClientText(font, Component.translatable(entry.nameKey), bounds.width), center, nameTop, ScreenRendering.MUTED_TEXT_COLOR)
        }
    }

    /** 繪製名次比例：每一列是名次、比例長條、場數與百分比。 */
    private fun renderRanks(context: GuiGraphics, layout: PlayerStatisticsLayout, offset: Int, statistics: PlayerStatistics) {
        renderCard(context, layout.ranks, offset)
        renderHeading(context, layout.ranks, offset, Component.translatable(MinecraftStatisticsScreenKeys.RANKS))
        val ranks = 1..statistics.playerCount
        val names = ranks.associateWith { Component.translatable(MinecraftStatisticsScreenKeys.RANK, it) }
        val counts = ranks.associateWith { Component.translatable(MinecraftStatisticsScreenKeys.RANK_MATCHES, statistics.matchCountByRank[it] ?: 0) }
        val nameWidth = names.values.maxOf(font::width)
        val countWidth = counts.values.maxOf(font::width)
        ranks.forEach { rank ->
            val row = layout.rankRow(rank)
            val top = offset + row.y
            val textY = centeredTextY(row, offset)
            context.drawString(font, names.getValue(rank), row.x, textY, ScreenRendering.TEXT_COLOR)
            val percent = PlayerStatisticsText.percent(statistics.rankRate(rank))
            context.drawString(font, percent, row.right - font.width(percent), textY, ScreenRendering.TEXT_COLOR)
            val countRight = row.right - font.width(FULL_PERCENT) - COLUMN_GAP
            context.drawString(font, counts.getValue(rank), countRight - font.width(counts.getValue(rank)), textY, ScreenRendering.MUTED_TEXT_COLOR)
            val barLeft = row.x + nameWidth + COLUMN_GAP
            val barRight = countRight - countWidth - COLUMN_GAP
            if (barRight <= barLeft) return@forEach
            val barTop = top + BAR_INSET
            val barBottom = top + row.height - BAR_INSET
            context.fill(barLeft, barTop, barRight, barBottom, BAR_TRACK_COLOR)
            val filled = ((barRight - barLeft) * (statistics.rankRate(rank) ?: 0.0)).toInt()
            context.fill(barLeft, barTop, barLeft + filled, barBottom, OPAQUE or rankColor(rank, statistics.playerCount))
        }
    }

    /** 繪製最近名次的折線圖：第一名在最上方，最近一場在最右側。 */
    private fun renderRecentRanks(context: GuiGraphics, layout: PlayerStatisticsLayout, offset: Int, statistics: PlayerStatistics) {
        renderCard(context, layout.recent, offset)
        renderHeading(context, layout.recent, offset, Component.translatable(MinecraftStatisticsScreenKeys.RECENT_RANKS, statistics.recentRanks.size))
        val chart = layout.chart
        (1..statistics.playerCount).forEach { rank ->
            val y = offset + layout.chartY(rank)
            context.fill(chart.x, y, chart.right, y + 1, GRID_COLOR)
            val label = rank.toString()
            val labelX = layout.recent.x + PlayerStatisticsLayout.CARD_PADDING
            context.drawString(font, label, labelX, y - FormScreenLayout.VISIBLE_TEXT_HEIGHT / 2 + 1, ScreenRendering.MUTED_TEXT_COLOR)
        }
        statistics.recentRanks.zipWithNext().forEachIndexed { age, (newer, older) ->
            renderLine(
                context = context,
                fromX = layout.chartX(age + 1),
                fromY = offset + layout.chartY(older),
                toX = layout.chartX(age),
                toY = offset + layout.chartY(newer),
            )
        }
        statistics.recentRanks.forEachIndexed { age, rank ->
            val x = layout.chartX(age)
            val y = offset + layout.chartY(rank)
            val radius = PlayerStatisticsLayout.CHART_POINT_RADIUS
            context.fill(x - radius, y - radius, x + radius + 1, y + radius + 1, OPAQUE or rankColor(rank, statistics.playerCount))
        }
        val captionTop = offset + layout.recent.bottom - PlayerStatisticsLayout.CARD_PADDING - FormScreenLayout.VISIBLE_TEXT_HEIGHT
        context.drawString(font, Component.translatable(MinecraftStatisticsScreenKeys.RECENT_RANKS_OLDER), chart.x, captionTop, ScreenRendering.MUTED_TEXT_COLOR)
        val newest = Component.translatable(MinecraftStatisticsScreenKeys.RECENT_RANKS_NEWER)
        context.drawString(font, newest, chart.right - font.width(newest), captionTop, ScreenRendering.MUTED_TEXT_COLOR)
    }

    /** 繪製詳細資訊：每一項名稱靠左、數值靠右。 */
    private fun renderDetails(context: GuiGraphics, layout: PlayerStatisticsLayout, offset: Int, entries: List<Entry>) {
        renderCard(context, layout.details, offset)
        renderHeading(context, layout.details, offset, Component.translatable(MinecraftStatisticsScreenKeys.DETAILS))
        entries.forEachIndexed { index, entry ->
            val bounds = layout.detail(index)
            if (index % layout.detailColumns == 0) {
                RowStripe(
                    left = layout.details.x + STRIPE_INSET,
                    top = offset + bounds.y,
                    right = layout.details.right - STRIPE_INSET,
                    bottom = offset + bounds.bottom,
                ).renderIfStriped(context, index / layout.detailColumns)
            }
            val textY = centeredTextY(bounds, offset)
            val valueLeft = bounds.right - font.width(entry.value)
            val name = fitClientText(font, Component.translatable(entry.nameKey), valueLeft - COLUMN_GAP - bounds.x)
            context.drawString(font, name, bounds.x, textY, ScreenRendering.MUTED_TEXT_COLOR)
            context.drawString(font, entry.value, valueLeft, textY, ScreenRendering.TEXT_COLOR)
        }
    }

    /** 繪製卡片標題。 */
    private fun renderHeading(context: GuiGraphics, card: Bounds, offset: Int, text: Component) {
        val left = card.x + PlayerStatisticsLayout.CARD_PADDING
        context.drawString(font, text, left, offset + card.y + PlayerStatisticsLayout.CARD_PADDING, ScreenRendering.SECTION_TEXT_COLOR)
    }

    /** 以指定倍率繪製文字，座標為放大後的左上角。 */
    private fun renderScaled(context: GuiGraphics, text: Component, x: Int, y: Int, scale: Float, color: Int) {
        val pose = context.pose()
        pose.pushPose()
        pose.translate(x.toFloat(), y.toFloat(), 0f)
        pose.scale(scale, scale, 1f)
        context.drawString(font, text, 0, 0, color)
        pose.popPose()
    }

    /** 由左到右繪製一條線段。每一欄像素填滿到下一欄的高度，陡的線段也不會斷開。 */
    private fun renderLine(context: GuiGraphics, fromX: Int, fromY: Int, toX: Int, toY: Int) {
        val width = toX - fromX
        repeat(width) { step ->
            val y = fromY + (toY - fromY) * step / width
            val next = fromY + (toY - fromY) * (step + 1) / width
            val top = minOf(y, next)
            context.fill(fromX + step, top, fromX + step + 1, top + abs(next - y).coerceAtLeast(1), LINE_COLOR)
        }
    }

    /** 讓文字在一列中垂直置中的 Y 座標。 */
    private fun centeredTextY(row: Bounds, offset: Int): Int = offset + row.y + (row.height - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2

    /** 名次的顏色。第一名與最後一名固定，中間的名次依序取用。 */
    private fun rankColor(rank: Int, playerCount: Int): Int = when (rank) {
        1 -> FIRST_COLOR
        playerCount -> LAST_COLOR
        2 -> SECOND_COLOR
        else -> MIDDLE_COLOR
    }

    /** 範圍是否包含一個位置。 */
    private fun Bounds.contains(pointerX: Int, pointerY: Int): Boolean = pointerX in x until right && pointerY in y until bottom

    /**
     * 一個帶有名稱與說明的數字。
     *
     * @property nameKey 名稱的翻譯鍵。
     * @property value 數值文字。
     * @property tooltipKey 說明的翻譯鍵。
     * @property count 比例的次數。不是比例時為 null。
     * @property color 數值的顏色。
     */
    class Entry(
        val nameKey: String,
        val value: String,
        val tooltipKey: String,
        val count: Count? = null,
        val color: Int = ScreenRendering.TEXT_COLOR,
    )

    /**
     * 比例的次數。
     *
     * @property total 符合的次數。
     * @property base 全部次數。
     */
    class Count(val total: Long, val base: Long)

    /** 卡片使用的顏色與尺寸。 */
    private companion object {
        /** 玩家名稱的放大倍率。 */
        const val NAME_SCALE = 1.5f

        /** 主要數字的放大倍率。 */
        const val VALUE_SCALE = 2f

        /** 一列中各欄之間的距離。 */
        const val COLUMN_GAP = 6

        /** 隔列底色與卡片左右緣的距離。 */
        const val STRIPE_INSET = 2

        /** 比例長條與這一列上下緣的距離。 */
        const val BAR_INSET = 3

        /** 百分比欄位最寬的文字。 */
        const val FULL_PERCENT = "100.0%"

        /** 平均順位的顏色。 */
        const val AVERAGE_RANK_COLOR = 0xFFC84A

        /** 和牌率的顏色。 */
        const val WIN_RATE_COLOR = 0x8CE084

        /** 放銃率的顏色。 */
        const val DEAL_IN_RATE_COLOR = 0xFF8A7A

        /** 比例長條的底色。 */
        const val BAR_TRACK_COLOR = 0x30FFFFFF

        /** 折線圖中各名次的橫線。 */
        const val GRID_COLOR = 0x28FFFFFF

        /** 折線的顏色。 */
        const val LINE_COLOR: Int = 0xB0FFFFFF.toInt()

        /** 不透明的 alpha。 */
        const val OPAQUE: Int = 0xFF000000.toInt()

        /** 第一名的顏色。 */
        const val FIRST_COLOR = 0xFFC84A

        /** 第二名的顏色。 */
        const val SECOND_COLOR = 0x6FC3D0

        /** 中間名次的顏色。 */
        const val MIDDLE_COLOR = 0x9AA5B1

        /** 最後一名的顏色。 */
        const val LAST_COLOR = 0xE06C6C
    }
}
