package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileFaceViewDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionReplayMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CardBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollbarLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseReplayState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.toHistoryAssetKey
import net.minecraft.client.gui.Font
import net.minecraft.network.chat.Component

/**
 * 牌譜回放的交易列表與場景下緣的交易說明。
 *
 * - 整局的交易依事件頁整理成列，事件頁沒變時沿用。
 * - 跟隨中時列表讓目前這筆保持可見；玩家自己捲動後停止跟隨。
 *
 * @property session 共用查詢、導航及呈現來源。
 */
internal class HistoryReplayTransactionList(
    private val session: HistoryBrowseSession,
) {
    /** 播放狀態，同一次瀏覽共用。 */
    private val playback = session.replayPlayback

    /** 拖曳捲軸時滑塊內的抓取位置。 */
    private var grabOffset = 0.0

    /** 交易列表的捲動位置。 */
    private var scroll = 0.0

    /** 上次整理的交易列與它所根據的事件頁。 */
    private var rowsCache: Pair<List<HistoryRoundEventsDto>, List<Row>>? = null

    /**
     * 繪製場景下緣的交易說明。
     *
     * @param context 繪製上下文。
     * @param font 字型。
     * @param bounds 說明的範圍。
     * @param replay 目前回放。
     * @param rows 整局的交易列。
     */
    fun renderCaption(context: GuiCanvas, font: Font, bounds: HistoryScreenLayout.Bounds, replay: HistoryBrowseReplayState?, rows: List<Row>) {
        replay ?: return
        val row = rows.getOrNull(replay.step - 1)
        val label = if (replay.step == 0) {
            Component.translatable(MinecraftHistoryScreenKeys.STATE_INITIAL).withStyle { it.withColor(ACCENT_COLOR) }
        } else {
            Component.translatable(MinecraftHistoryScreenKeys.REPLAY_CAPTION, replay.step).withStyle { it.withColor(ACCENT_COLOR) }
        }
        val summary = row?.summary
        val tile = row?.tile
        val tileSpace = if (tile != null) SMALL_TILE_WIDTH + TILE_GAP else 0
        val available = (bounds.width - CAPTION_PADDING * 2 - tileSpace).coerceAtLeast(1)
        val prefix = label.copy().append("  ")
        val summaryWidth = available - font.width(prefix)
        // 太窄時先縮短摘要，步數保留原本的顏色。
        val line = if (summary == null || summaryWidth <= 0) fitClientText(font, label, available) else prefix.append(fitClientText(font, summary, summaryWidth))
        val lineWidth = font.width(line)
        val left = bounds.x + (bounds.width - lineWidth - tileSpace) / 2
        context.drawString(font, line, left, bounds.y + (bounds.height - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2, TEXT_COLOR)
        tile?.let { renderTile(context, it, left + lineWidth + TILE_GAP, bounds.y + (bounds.height - SMALL_TILE_HEIGHT) / 2) }
    }

    /**
     * 繪製交易列表。跟隨中時讓目前這筆保持可見。
     *
     * @param context 繪製上下文。
     * @param font 字型。
     * @param bounds 列表的範圍。
     * @param scrollbarX 捲軸的左界。
     * @param replay 目前回放。
     * @param rows 整局的交易列。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 游標指著的交易提示。沒有時為 null。
     */
    fun render(
        context: GuiCanvas,
        font: Font,
        bounds: HistoryScreenLayout.Bounds,
        scrollbarX: Int,
        replay: HistoryBrowseReplayState?,
        rows: List<Row>,
        mouseX: Int,
        mouseY: Int,
    ): List<Component>? {
        replay ?: return null
        val contentHeight = contentHeight(rows)
        if (playback.following && replay.step > 0) {
            val rowTop = (replay.step - 1) * ROW_STEP
            if (rowTop < scroll || rowTop + ROW_HEIGHT > scroll + bounds.height) scroll = (rowTop - (bounds.height - ROW_HEIGHT) / 2).toDouble()
        }
        scroll = scroll.coerceIn(0.0, (contentHeight - bounds.height).coerceAtLeast(0).toDouble())
        var tooltip: List<Component>? = null
        context.enableScissor(bounds.x, bounds.y, bounds.right, bounds.bottom)
        rows.forEachIndexed { index, row ->
            val top = bounds.y + index * ROW_STEP - scroll.toInt()
            if (top + ROW_HEIGHT < bounds.y || top > bounds.bottom) return@forEachIndexed
            val step = index + 1
            val hovered = mouseX >= bounds.x && mouseX < bounds.right && mouseY >= maxOf(top, bounds.y) && mouseY < minOf(top + ROW_HEIGHT, bounds.bottom)
            context.fillBackground(
                background = if (hovered) InterfaceBackground.CARD_HOVER else InterfaceBackground.CARD,
                left = bounds.x,
                top = top,
                right = bounds.right,
                bottom = top + ROW_HEIGHT,
                color = if (hovered) CardBackground.NEUTRAL_HOVER_COLOR else CardBackground.NEUTRAL_COLOR,
            )
            val future = step > replay.step
            context.drawString(font, fitClientText(font, row.heading, bounds.width - ROW_PADDING * 2), bounds.x + ROW_PADDING, top + ROW_PADDING, if (future) FUTURE_HEADING_COLOR else ACCENT_COLOR)
            val tileSpace = if (row.tile != null) SMALL_TILE_WIDTH + TILE_GAP else 0
            val summary = row.summary?.let { fitClientText(font, it, (bounds.width - ROW_PADDING * 2 - tileSpace).coerceAtLeast(1)) }
            val summaryY = top + ROW_PADDING + LINE_HEIGHT
            summary?.let { context.drawString(font, it, bounds.x + ROW_PADDING, summaryY, if (future) FUTURE_TEXT_COLOR else TEXT_COLOR) }
            row.tile?.let { tile ->
                val tileX = bounds.x + ROW_PADDING + (summary?.let(font::width) ?: 0) + TILE_GAP
                renderTile(context, tile, tileX, summaryY - (SMALL_TILE_HEIGHT - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2)
            }
            row.marker?.let { context.fill(bounds.right - MARKER_STRIP_WIDTH, top, bounds.right, top + ROW_HEIGHT, OPAQUE or markerColor(it)) }
            if (step == replay.step) context.renderOutline(bounds.x, top, bounds.width, ROW_HEIGHT, CURRENT_OUTLINE)
            if (hovered) tooltip = listOfNotNull(row.heading, row.summary)
        }
        context.disableScissor()
        VerticalScrollbar.render(context, scrollbarX, scrollbar(bounds, contentHeight))
        return tooltip
    }

    /**
     * 按下捲軸時開始拖曳。
     *
     * @param bounds 列表的範圍。
     * @param scrollbarX 捲軸的左界。
     * @param replay 目前回放。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 按在可以捲動的捲軸上、開始拖曳時為 true。
     */
    fun pressScrollbar(bounds: HistoryScreenLayout.Bounds, scrollbarX: Int, replay: HistoryBrowseReplayState, mouseX: Double, mouseY: Double): Boolean {
        val contentHeight = contentHeight(rows(replay))
        val bar = scrollbar(bounds, contentHeight)
        if (bar.maximumScroll <= 0 || mouseX < scrollbarX - 1 || mouseX >= scrollbarX + VerticalScrollbar.WIDTH + 1 || mouseY < bounds.y || mouseY >= bounds.bottom) return false
        grabOffset = bar.grabOffset(mouseY)
        dragScrollbar(bounds, replay, mouseY)
        return true
    }

    /**
     * 點擊交易列時移到那一筆交易。點在兩列之間的空隙時沒有作用。
     *
     * @param bounds 列表的範圍。
     * @param replay 目前回放。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param moveTo 移到指定步數。
     * @return 游標在列表範圍內時為 true。
     */
    fun clickRow(bounds: HistoryScreenLayout.Bounds, replay: HistoryBrowseReplayState, mouseX: Double, mouseY: Double, moveTo: (Int) -> Unit): Boolean {
        if (mouseX < bounds.x || mouseX >= bounds.right || mouseY < bounds.y || mouseY >= bounds.bottom) return false
        val position = mouseY - bounds.y + scroll
        val index = (position / ROW_STEP).toInt()
        if (index in rows(replay).indices && position - index * ROW_STEP < ROW_HEIGHT) moveTo(index + 1)
        return true
    }

    /**
     * 依捲軸拖曳位置更新交易列表的捲動。
     *
     * @param bounds 列表的範圍。
     * @param replay 目前回放。
     * @param mouseY 游標垂直座標。
     */
    fun dragScrollbar(bounds: HistoryScreenLayout.Bounds, replay: HistoryBrowseReplayState, mouseY: Double) {
        scroll = scrollbar(bounds, contentHeight(rows(replay))).scrollIndexFor(mouseY, grabOffset).toDouble()
        playback.scrolled()
    }

    /**
     * 以滾輪捲動交易列表。
     *
     * @param amount 捲動量。
     */
    fun scrollBy(amount: Double) {
        scroll -= amount * ROW_STEP
        playback.scrolled()
    }

    /**
     * 全部交易列的高度。
     *
     * @param rows 整局的交易列。
     * @return 高度，包含列與列之間的距離，不含最後一列下方的距離。
     */
    fun contentHeight(rows: List<Row>): Int = (rows.size * ROW_STEP - (ROW_STEP - ROW_HEIGHT)).coerceAtLeast(0)

    /** 換局時回到列表頂端。 */
    fun resetScroll() {
        scroll = 0.0
    }

    /**
     * 整理整局的交易列。事件頁沒變時沿用上次的結果。
     *
     * @param replay 目前回放。
     * @return 依交易順序排列的列。
     */
    fun rows(replay: HistoryBrowseReplayState): List<Row> {
        rowsCache?.takeIf { it.first == replay.eventPages }?.let { return it.second }
        val ruleId = session.controller.state.value.summary?.detail?.summary?.ruleId
        val markers = session.eventPresenter.replayMarkers(ruleId, replay.eventPages.flatMap { it.transactions })
        val built = replay.eventPages.flatMap { page ->
            session.eventPresenter.present(page, ruleId).transactions.map { transaction -> page.identity to transaction }
        }.mapIndexed { index, (identity, transaction) ->
            val fact = transaction.facts.firstOrNull { it.actorSeat != null } ?: transaction.facts.firstOrNull()
            val summary = fact?.let { found -> found.actorSeat?.let { session.seatName(identity, it).copy().append(" ").append(found.text) } ?: found.text }
                ?: if (transaction.isOpening) Component.translatable(MinecraftHistoryScreenKeys.ROUND_OPENING) else null
            Row(
                heading = Component.translatable(MinecraftHistoryScreenKeys.ROUND_TRANSACTION, transaction.index + 1, HistoryScreenText.timeOfDay(transaction.occurredAtEpochMillis)),
                summary = summary,
                tile = fact?.let { it.directTiles.firstOrNull() ?: it.revealedTiles.firstOrNull() },
                marker = markers[index],
            )
        }
        rowsCache = replay.eventPages to built
        return built
    }

    /**
     * 取得某一步那筆交易的標記種類。
     *
     * @param replay 目前回放。
     * @param step 步數。0 是初始牌面，沒有交易。
     * @return 標記種類。沒有標記或事件還沒讀到時為 null。
     */
    fun markerAt(replay: HistoryBrowseReplayState, step: Int): GameActionReplayMarker? = if (step <= 0) null else rows(replay).getOrNull(step - 1)?.marker

    /**
     * 交易列表捲軸的位置。
     *
     * @param bounds 列表的範圍。
     * @param contentHeight 全部交易列的高度。
     * @return 捲軸幾何。
     */
    private fun scrollbar(bounds: HistoryScreenLayout.Bounds, contentHeight: Int): ScrollbarLayout = ScrollbarLayout(
        trackTop = bounds.y,
        trackBottom = bounds.bottom,
        itemCount = contentHeight,
        visibleItemCount = bounds.height,
        scrollIndex = scroll.toInt(),
        minimumThumbHeight = VerticalScrollbar.MINIMUM_THUMB_HEIGHT,
    )

    /**
     * 繪製一張小牌。
     *
     * @param context 繪製上下文。
     * @param tile 牌面。
     * @param x 左界。
     * @param y 上界。
     */
    private fun renderTile(context: GuiCanvas, tile: TileFaceViewDto, x: Int, y: Int) {
        val asset = tile.toHistoryAssetKey(registry = session.tileAssets, registries = session.networkRegistries)
        session.tileFaces.renderGui(context, asset, x, y, SMALL_TILE_WIDTH, SMALL_TILE_HEIGHT, appearance = session.tileAppearance())
    }

    /**
     * 交易列表的一列。
     *
     * @property heading 交易編號與時間。
     * @property summary 這筆交易做了什麼。沒有內容時為 null。
     * @property tile 跟在說明後面的牌。沒有時為 null。
     * @property marker 回放標記種類。不標記時為 null。
     */
    data class Row(
        val heading: Component,
        val summary: Component?,
        val tile: TileFaceViewDto?,
        val marker: GameActionReplayMarker?,
    )

    /** 列表尺寸與配色。 */
    companion object {
        /** 文字列高。 */
        private const val LINE_HEIGHT = 10

        /** 交易說明左右的內距。 */
        private const val CAPTION_PADDING = 6

        /** 交易列高度。 */
        private const val ROW_HEIGHT = 24

        /** 交易列的間距與高度合計。 */
        private const val ROW_STEP = 26

        /** 交易列的內距。 */
        private const val ROW_PADDING = 3

        /** 交易列右側標記色條的寬度。 */
        private const val MARKER_STRIP_WIDTH = 2

        /** 小牌寬度。 */
        private const val SMALL_TILE_WIDTH = 8

        /** 小牌高度。 */
        private const val SMALL_TILE_HEIGHT = 11

        /** 文字與小牌之間的距離。 */
        private const val TILE_GAP = 3

        /** 一般文字。 */
        private const val TEXT_COLOR = 0xFFFFFF

        /** 強調文字。 */
        private const val ACCENT_COLOR = 0x8ED5DF

        /** 還沒播到的交易標題。 */
        private const val FUTURE_HEADING_COLOR = 0x6F8F94

        /** 還沒播到的交易說明。 */
        private const val FUTURE_TEXT_COLOR = 0x9A9A9A

        /** 鳴牌標記：最常出現，用低彩度的青灰色，不搶過宣告與和牌。 */
        private const val MELD_COLOR = 0x7FA39A

        /** 宣告標記。 */
        private const val DECLARATION_COLOR = 0x55AAFF

        /** 和牌標記。 */
        private const val WIN_COLOR = 0xFFD54F

        /** 將 RGB 配色轉為不透明 ARGB 的 alpha 位元。 */
        private const val OPAQUE = 0xFF000000.toInt()

        /** 目前交易的外框。 */
        private const val CURRENT_OUTLINE = 0xFFFFFFFF.toInt()

        /**
         * 回放標記的顏色。
         *
         * @param marker 標記種類。
         * @return RGB 顏色。
         */
        fun markerColor(marker: GameActionReplayMarker): Int = when (marker) {
            GameActionReplayMarker.MELD -> MELD_COLOR
            GameActionReplayMarker.DECLARATION -> DECLARATION_COLOR
            GameActionReplayMarker.WIN -> WIN_COLOR
        }
    }
}
