package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.PixelIcon
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.PixelIcons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryTileGroupRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import kotlin.math.ceil

/**
 * 繪製近期最大和牌與和牌條目達成次數兩張卡片。
 *
 * @property font 文字繪製器。
 * @property texts 和牌的文字。
 * @property tiles 牌面的繪製。
 * @property tileAssets 規則指定的牌組外觀。
 */
internal class StatisticsWinCards(
    private val font: Font,
    private val texts: StatisticsWinText,
    private val tiles: HistoryTileGroupRenderer,
    private val tileAssets: MinecraftTileAssetRegistry,
) {
    /** 卡片共用的底色、標題與分欄項目的繪製。 */
    private val drawing = StatisticsCardDrawing(font)

    /**
     * 準備一份對局數據中和牌的內容。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param statistics 對局數據。
     * @param cardWidth 卡片的寬度。
     * @param patternsExpanded 是否展開和牌條目。
     * @return 繪製與計算版面需要的內容。
     */
    fun content(ruleModuleId: String, statistics: PlayerStatisticsDto, cardWidth: Int, patternsExpanded: Boolean): Content {
        val hand = statistics.recentLargestWin
        val width = cardWidth - PlayerStatisticsLayout.CARD_PADDING * 2
        val text = if (hand == null) {
            Component.translatable(MinecraftStatisticsScreenKeys.RECENT_WIN_NONE, PlayerStatisticsLayout.RECENT_COUNT)
        } else {
            texts.entries(ruleModuleId, statistics.patternFieldId, hand)
        }
        return Content(
            ruleModuleId = ruleModuleId,
            size = hand?.let { texts.size(ruleModuleId, it) },
            tiles = hand?.let { StatisticsWonHandTiles.of(it, maxWidth = width, maxHeight = PlayerStatisticsLayout.WIN_TILE_HEIGHT) },
            lines = text?.let { font.split(it, width) }.orEmpty(),
            patterns = if (statistics.patternFieldId == null) null else texts.patterns(statistics),
            patternsExpanded = patternsExpanded,
        )
    }

    /**
     * 繪製兩張卡片。
     *
     * @param context 繪製上下文。
     * @param layout 目前版面。
     * @param offset 內容上界扣掉捲動偏移的 Y 座標。
     * @param content 和牌的內容。
     * @param pointerX 游標水平座標。
     * @param pointerY 游標垂直座標。游標不在內容區時為範圍外的座標。
     * @return 游標所指牌的說明。沒有指向牌時為 null。
     */
    fun render(context: GuiCanvas, layout: PlayerStatisticsLayout, offset: Int, content: Content, pointerX: Int, pointerY: Int): List<Component>? {
        renderPatterns(context, layout, offset, content, pointerX, pointerY)
        return renderWin(context, layout, offset, content, pointerX, pointerY)
    }

    /**
     * 游標所指標題的說明。
     *
     * @param layout 目前版面。
     * @param pointerX 游標水平座標。
     * @param pointerY 游標垂直座標，以內容上界為 0。
     * @return 說明的每一行。游標不在標題上時為 null。
     */
    fun tooltip(layout: PlayerStatisticsLayout, pointerX: Int, pointerY: Int): List<Component>? {
        val text = when {
            layout.win.copy(height = layout.winTilesY - layout.win.y).contains(pointerX.toDouble(), pointerY.toDouble()) ->
                Component.translatable(MinecraftStatisticsScreenKeys.RECENT_WIN_TOOLTIP, PlayerStatisticsLayout.RECENT_COUNT)
            layout.patternsHeader?.contains(pointerX.toDouble(), pointerY.toDouble()) == true -> Component.translatable(MinecraftStatisticsScreenKeys.PATTERNS_TOOLTIP)
            else -> return null
        }
        return text.string.lines().map { Component.literal(it).withStyle(ChatFormatting.GRAY) }
    }

    /** 繪製近期最大和牌：右上角的大小與得分、一列牌與和牌條目。回傳游標所指牌的說明。 */
    private fun renderWin(context: GuiCanvas, layout: PlayerStatisticsLayout, offset: Int, content: Content, pointerX: Int, pointerY: Int): List<Component>? {
        val left = layout.win.x + PlayerStatisticsLayout.CARD_PADDING
        val heading = Component.translatable(MinecraftStatisticsScreenKeys.RECENT_WIN)
        drawing.card(context, layout.win, offset)
        drawing.heading(context, layout.win, offset, heading)
        content.size?.let { size ->
            val right = layout.win.right - PlayerStatisticsLayout.CARD_PADDING
            val text = fitClientText(font, size, right - left - font.width(heading) - HEADING_GAP)
            context.drawString(font, text, right - font.width(text), offset + layout.win.y + PlayerStatisticsLayout.CARD_PADDING, SIZE_COLOR)
        }
        content.lines.forEachIndexed { index, line ->
            context.drawString(font, line, left, offset + layout.winTextY + index * PlayerStatisticsLayout.WIN_LINE_HEIGHT, ScreenRendering.MUTED_TEXT_COLOR)
        }
        return content.tiles?.let { row ->
            tiles.render(
                context = context,
                layout = row.layout,
                catalog = row.faces,
                x = left,
                y = offset + layout.winTilesY,
                mouseX = pointerX,
                mouseY = pointerY,
                appearance = tileAssets.findAppearanceForRule(content.ruleModuleId) ?: BuiltInMinecraftTileAppearances.DEFAULT,
                showCatalogIndex = false,
            )?.tooltip
        }
    }

    /** 繪製和牌條目達成次數：可以展開的標題，展開後每一項名稱靠左、次數靠右。 */
    private fun renderPatterns(context: GuiCanvas, layout: PlayerStatisticsLayout, offset: Int, content: Content, pointerX: Int, pointerY: Int) {
        val card = layout.patterns ?: return
        val hovered = layout.patternsHeader?.contains(pointerX.toDouble(), (pointerY - offset).toDouble()) == true
        drawing.clickableCard(context, card, offset, hovered)
        drawing.heading(context, card, offset, texts.patternsName(content.ruleModuleId))
        val right = card.right - PlayerStatisticsLayout.CARD_PADDING
        val headerCenter = offset + card.y + PlayerStatisticsLayout.PATTERNS_HEADER_HEIGHT / 2
        if (content.patternsExpanded) {
            PixelIcons.arrow(
                context = context,
                x = right - PixelIcons.ARROW_WIDTH,
                y = headerCenter - PixelIcons.ARROW_HEIGHT / 2,
                pointsUp = false,
                color = ScreenRendering.SECTION_TEXT_COLOR,
            )
        } else {
            PixelIcons.icon(
                context = context,
                icon = PixelIcon.OPEN_RIGHT,
                x = right - PixelIcons.ARROW_WIDTH / 2 - PixelIcon.OPEN_RIGHT.width / 2,
                y = headerCenter - PixelIcon.OPEN_RIGHT.height / 2,
                color = ScreenRendering.SECTION_TEXT_COLOR,
            )
            return
        }
        if (content.patterns.isNullOrEmpty()) {
            val row = checkNotNull(layout.pattern(0))
            context.drawString(font, Component.translatable(MinecraftStatisticsScreenKeys.PATTERNS_NONE), row.x, drawing.centeredTextY(row, offset), ScreenRendering.MUTED_TEXT_COLOR)
        }
        content.patterns.orEmpty().forEachIndexed { index, pattern ->
            drawing.cell(
                context = context,
                card = card,
                bounds = checkNotNull(layout.pattern(index)),
                offset = offset,
                stripeRow = (index / layout.detailColumns).takeIf { index % layout.detailColumns == 0 },
                name = pattern.name,
                value = Component.translatable(MinecraftStatisticsScreenKeys.PATTERNS_COUNT, pattern.count),
            )
        }
    }

    /**
     * 兩張卡片的內容。
     *
     * @property ruleModuleId 規則模組 ID。
     * @property size 最大和牌的大小與得分。沒有和牌時為 null。
     * @property tiles 最大和牌排成一列的牌。沒有牌面時為 null。
     * @property lines 牌下方的文字：和牌條目，或沒有和牌的說明。
     * @property patterns 各個和牌條目的次數。規則不累計和牌條目時為 null。
     * @property patternsExpanded 是否展開和牌條目。
     */
    class Content(
        val ruleModuleId: String,
        val size: Component?,
        val tiles: StatisticsWonHandTiles?,
        val lines: List<FormattedCharSequence>,
        val patterns: List<StatisticsWinText.Pattern>?,
        val patternsExpanded: Boolean,
    ) {
        /** 牌列的高度。沒有牌列時為 0。 */
        val tilesHeight: Int get() = tiles?.let { ceil(it.layout.height).toInt() } ?: 0

        /** 版面中和牌條目的項目數。展開但沒有條目時保留一項給說明，收合時為 0，沒有卡片時為 null。 */
        val shownPatternCount: Int? get() = patterns?.let { if (patternsExpanded) it.size.coerceAtLeast(1) else 0 }
    }

    private companion object {
        /** 標題與右側文字之間的最小距離。 */
        const val HEADING_GAP = 8

        /** 和牌大小與得分的顏色。 */
        const val SIZE_COLOR = 0xFFC84A
    }
}
