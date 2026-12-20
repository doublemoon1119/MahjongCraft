package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryFactTypeKeys
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryParticipantSummaryDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayFactDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundOutcomeDto
import com.doublemoon1119.mahjongcraft.logic.module.SettlementPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollbarLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseReplayState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryCardRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryCardRowsBuilder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryCardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryFactPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryOutcomeCardRows
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryReplaySettlementPages
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryRoundEventPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryWinningHandSource
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import kotlin.math.max

/**
 * 回放的結算卡片，疊在場景中間偏下，內容與事件頁的結算相同：顯示這一局到目前這一步為止最近的結算，例如胡牌後的
 * 後續處理那一步仍顯示剛才的胡牌結算。
 *
 * - 要顯示哪幾頁見 [HistoryReplaySettlementPages]：本局結果確定後依序列出每筆胡牌與整局合計。
 * - 有多頁時標題列有換頁按鈕，預設顯示第一頁；同一筆結算期間換步保持在同一頁，換到另一筆結算時回到第一頁。
 * - 預設收起，由玩家展開。展開後換步仍保持展開，換局時回到收起並回到第一頁。內容放不下時可用滾輪或拖動捲軸捲動。
 *
 * @property session 規則與事件的來源。
 * @property textRenderer 文字繪製器。
 * @property outcomeRows 結算內容的各列。
 * @property rowRenderer 各列的繪製。
 * @property eventPresenter 交易的呈現。
 * @property actorText 依初始座位取得玩家名稱。
 * @property participant 依初始座位取得頭像來源。
 * @property paymentReasonIds 依目前回放取得規則的收付原因，整局合計用來補回只有和牌、放槍或被自摸一項的玩家。不知道時為 null。
 */
internal class HistoryReplaySettlementCard(
    private val session: HistoryBrowseSession,
    private val textRenderer: Font,
    private val outcomeRows: HistoryOutcomeCardRows,
    private val rowRenderer: HistoryCardRowRenderer,
    private val eventPresenter: HistoryRoundEventPresenter,
    private val actorText: (Int) -> Component,
    private val participant: (Int) -> HistoryParticipantSummaryDto?,
    private val paymentReasonIds: (HistoryBrowseReplayState) -> SettlementPaymentReasonIds?,
) {
    /** 卡片是否收起。 */
    var collapsed = true

    /** 目前顯示的局序號與結算所在的交易索引。換局時收起，換一筆結算時捲回頂端。 */
    private var shownSettlement: Pair<Int, Int>? = null

    /** 目前顯示第幾頁，從 0 起算。 */
    private var page = 0

    /** 上一次畫出的上一頁與下一頁按鈕範圍。只有一頁時為 null。 */
    private var pageButtons: Pair<HistoryScreenLayout.Bounds, HistoryScreenLayout.Bounds>? = null

    /** 上一次畫出時的頁數。 */
    private var pageCount = 0

    /** 已算好的頁面，依事件頁與步數。 */
    private var pagesCache: Triple<List<HistoryRoundEventsDto>, Int, List<HistoryReplaySettlementPages.Page>>? = null

    /** 上一次畫出的捲軸位置與幾何。沒有捲軸時為 null。 */
    private var scrollbar: Pair<Int, ScrollbarLayout>? = null

    /** 是否正在拖動捲軸。 */
    private var scrollDragging = false

    /** 拖動時游標在捲軸滑塊內的抓取偏移。 */
    private var scrollGrabOffset = 0.0

    /** 內容的捲動偏移。 */
    private var scroll = 0.0

    /** 已排好的內容，依局序號、頁面與寬度。 */
    private var cache: Pair<Triple<Int, HistoryReplaySettlementPages.Page, Int>, List<HistoryCardRow>>? = null

    /** 上一次畫出的範圍。沒有畫出時為 null。 */
    var bounds: HistoryScreenLayout.Bounds? = null
        private set

    /**
     * 到目前這一步為止是否有結算可以顯示。
     *
     * @param replay 目前回放。
     * @return 有結算時為 true。
     */
    fun available(replay: HistoryBrowseReplayState?): Boolean = replay != null && pages(replay).isNotEmpty()

    /**
     * 畫出卡片。還沒有結算或已收起時不畫。
     *
     * @param context 繪製上下文。
     * @param scene 場景範圍。
     * @param bottom 卡片下緣不超過的位置，例如全螢幕控制列的上緣。
     * @param replay 目前回放。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 游標指著的內容提示。沒有時為 null。
     */
    fun render(context: GuiGraphics, scene: HistoryScreenLayout.Bounds, bottom: Int, replay: HistoryBrowseReplayState?, mouseX: Int, mouseY: Int): List<Component>? {
        bounds = null
        pageButtons = null
        replay ?: return null
        val pages = pages(replay)
        follow(replay)
        pageCount = pages.size
        page = page.coerceIn(0, max(0, pages.size - 1))
        scrollbar = null
        if (collapsed || pages.isEmpty()) return null
        val width = minOf(scene.width - MARGIN * 2, MAX_WIDTH)
        if (width <= 0) return null
        val shownPage = pages[page]
        val rows = rows(replay, shownPage, width - PADDING * 2)
        if (rows.isEmpty()) return null
        val contentHeight = rows.sumOf { it.height }
        val maxHeight = ((bottom - scene.y) * MAX_HEIGHT_RATIO).toInt()
        val height = minOf(contentHeight + TITLE_HEIGHT + PADDING * 2, maxHeight).coerceAtLeast(TITLE_HEIGHT + PADDING * 2)
        val card = HistoryScreenLayout.Bounds(x = scene.x + (scene.width - width) / 2, y = bottom - MARGIN - height, width = width, height = height)
        bounds = card
        context.fill(card.x, card.y, card.right, card.bottom, BACKGROUND)
        val title = title(replay, shownPage)
        context.drawString(textRenderer, title, card.x + PADDING, card.y + PADDING, HistoryCardStyle.ACCENT_COLOR)
        if (pages.size > 1) renderPageButtons(context, card.x + PADDING + textRenderer.width(title) + PAGE_GAP, card.y + PADDING, pages.size, mouseX, mouseY)
        val contentTop = card.y + PADDING + TITLE_HEIGHT
        val viewHeight = card.bottom - PADDING - contentTop
        scroll = scroll.coerceIn(0.0, max(0, contentHeight - viewHeight).toDouble())
        val hovered = mouseX in card.x until card.right && mouseY in contentTop until card.bottom - PADDING
        var tooltip: List<Component>? = null
        context.enableScissor(card.x, contentTop, card.right, card.bottom - PADDING)
        try {
            var y = contentTop - scroll.toInt()
            rows.forEach { row ->
                if (y + row.height >= contentTop && y < card.bottom) {
                    rowRenderer.render(context, row, card.x + PADDING, y, hovered, mouseX, mouseY)?.let { tooltip = it }
                }
                y += row.height
            }
        } finally {
            context.disableScissor()
        }
        if (contentHeight > viewHeight) {
            val layout = ScrollbarLayout(
                trackTop = contentTop,
                trackBottom = contentTop + viewHeight,
                itemCount = contentHeight,
                visibleItemCount = viewHeight,
                scrollIndex = scroll.toInt(),
                minimumThumbHeight = VerticalScrollbar.MINIMUM_THUMB_HEIGHT,
            )
            val left = card.right - VerticalScrollbar.WIDTH - 2
            scrollbar = left to layout
            VerticalScrollbar.render(context = context, left = left, layout = layout)
        }
        return tooltip
    }

    /**
     * 游標是否在卡片上。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 在卡片上時為 true。
     */
    fun contains(mouseX: Double, mouseY: Double): Boolean = bounds?.let { mouseX >= it.x && mouseX < it.right && mouseY >= it.y && mouseY < it.bottom } == true

    /**
     * 在卡片上捲動內容。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param amount 滾輪量。
     * @return 游標在卡片上時為 true。
     */
    fun mouseScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        if (!contains(mouseX, mouseY)) return false
        scroll -= amount * HistoryCardStyle.LINE_HEIGHT * SCROLL_LINES
        return true
    }

    /**
     * 按下換頁按鈕時換頁；按下捲軸時開始拖動，按在軌道空白處時跳到那裡。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 按在換頁按鈕或捲軸上時為 true。
     */
    fun mouseClicked(mouseX: Double, mouseY: Double): Boolean {
        pageButtons?.let { (previous, next) ->
            val step = when {
                previous.contains(mouseX, mouseY) -> -1
                next.contains(mouseX, mouseY) -> 1
                else -> 0
            }
            if (step != 0) {
                page = (page + step).coerceIn(0, pageCount - 1)
                scroll = 0.0
                return true
            }
        }
        val (left, layout) = scrollbar ?: return false
        if (mouseX < left - SCROLLBAR_HIT_PADDING || mouseX >= left + VerticalScrollbar.WIDTH + SCROLLBAR_HIT_PADDING) return false
        if (mouseY < layout.trackTop || mouseY >= layout.trackBottom) return false
        scrollDragging = true
        scrollGrabOffset = layout.grabOffset(mouseY)
        scroll = layout.scrollIndexFor(mouseY, scrollGrabOffset).toDouble()
        return true
    }

    /**
     * 拖動捲軸時跟著游標捲動。
     *
     * @param mouseY 游標垂直座標。
     * @return 正在拖動時為 true。
     */
    fun mouseDragged(mouseY: Double): Boolean {
        if (!scrollDragging) return false
        scrollbar?.let { (_, layout) -> scroll = layout.scrollIndexFor(mouseY, scrollGrabOffset).toDouble() }
        return true
    }

    /**
     * 放開滑鼠時結束拖動。
     *
     * @return 原本正在拖動時為 true。
     */
    fun mouseReleased(): Boolean = endDrag()

    /**
     * 結束捲軸拖動，例如放開滑鼠或版面重建時。
     *
     * @return 原本正在拖動時為 true。
     */
    fun endDrag(): Boolean {
        val dragging = scrollDragging
        scrollDragging = false
        return dragging
    }

    /**
     * 到目前這一步為止最近一筆帶結算的交易。
     *
     * @param replay 目前回放。
     * @return 交易索引。還沒有結算時為 null。
     */
    private fun latestSettlementIndex(replay: HistoryBrowseReplayState): Int? = replay.eventPages
        .flatMap { it.transactions }
        .filter { transaction ->
            transaction.index < replay.step &&
                transaction.facts.any { fact ->
                    (fact as? HistoryReplayFactDto.Completion)?.outcome != null || (fact as? HistoryReplayFactDto.RuleEffect)?.outcome != null
                }
        }
        .maxOfOrNull { it.index }

    /**
     * 一筆交易中帶結算的事實。
     *
     * @param replay 目前回放。
     * @param index 交易索引。
     * @return 呈現內容與保存原文。沒有時為空。
     */
    private fun outcomeFacts(replay: HistoryBrowseReplayState, index: Int): List<HistoryFactPresentation> {
        val page = replay.eventPages.firstOrNull { page -> page.transactions.any { it.index == index } } ?: return emptyList()
        val ruleId = session.controller.state.value.summary?.detail?.summary?.ruleId
        return eventPresenter.present(page, ruleId).transactions.firstOrNull { it.index == index }?.facts?.filter { it.outcome != null }.orEmpty()
    }

    /**
     * 目前這一步有幾頁。
     *
     * @param replay 目前回放。
     * @return 頁數。沒有回放或還沒有結算時為 0。
     */
    fun pageCount(replay: HistoryBrowseReplayState?): Int = replay?.let { pages(it).size } ?: 0

    /**
     * 翻到指定的頁。
     *
     * @param replay 目前回放。
     * @param index 頁碼，從 0 起算。
     * @return 有這一頁時為 true。
     */
    fun showPage(replay: HistoryBrowseReplayState, index: Int): Boolean {
        follow(replay)
        if (index !in pages(replay).indices) return false
        page = index
        scroll = 0.0
        return true
    }

    /**
     * 跟上目前顯示的結算：換局時收起並回到第一頁，換到另一筆結算時回到第一頁。
     *
     * @param replay 目前回放。
     */
    private fun follow(replay: HistoryBrowseReplayState) {
        val index = latestSettlementIndex(replay)
        if (replay.roundNumber != shownSettlement?.first) collapsed = true
        if (replay.roundNumber to (index ?: -1) != shownSettlement) {
            shownSettlement = replay.roundNumber to (index ?: -1)
            scroll = 0.0
            page = 0
        }
    }

    /**
     * 本局到目前這一步為止要顯示的頁面。
     *
     * @param replay 目前回放。
     * @return 頁面。還沒有結算時為空。
     */
    private fun pages(replay: HistoryBrowseReplayState): List<HistoryReplaySettlementPages.Page> {
        pagesCache?.takeIf { it.first === replay.eventPages && it.second == replay.step }?.let { return it.third }
        return HistoryReplaySettlementPages.pages(settlementEntries(replay), replay.step).also { pagesCache = Triple(replay.eventPages, replay.step, it) }
    }

    /**
     * 本局所有帶結算的交易，包含目前這一步之後的，用來判斷本局之後是否還會繼續。
     *
     * @param replay 目前回放。
     * @return 依先後排列的交易。
     */
    private fun settlementEntries(replay: HistoryBrowseReplayState): List<HistoryReplaySettlementPages.Entry> = replay.eventPages
        .flatMap { it.transactions }
        .sortedBy { it.index }
        .mapNotNull { transaction ->
            val outcomes = transaction.facts.mapNotNull(::typedOutcome)
            if (outcomes.isEmpty()) return@mapNotNull null
            HistoryReplaySettlementPages.Entry(
                transactionIndex = transaction.index,
                win = outcomes.any { it.first == HistoryFactTypeKeys.WIN_SETTLED },
                roundEnd = outcomes.firstOrNull { it.first == HistoryFactTypeKeys.ROUND_COMPLETED }?.second?.classification,
            )
        }

    /**
     * 帶結算的事實與它的種類。規則效果結束本局時當成局完成。
     *
     * @param fact 事實。
     * @return 事實種類與結算。沒有結算時為 null。
     */
    private fun typedOutcome(fact: HistoryReplayFactDto): Pair<String, HistoryRoundOutcomeDto>? = when (fact) {
        is HistoryReplayFactDto.Completion -> fact.outcome?.let { fact.typeKey to it }
        is HistoryReplayFactDto.RuleEffect -> fact.outcome?.let { HistoryFactTypeKeys.ROUND_COMPLETED to it }
        else -> null
    }

    /**
     * 一頁的標題：整局合計為「本局結束」，沒有人胡牌的流局為「流局」，其他為「結算」。
     *
     * @param replay 目前回放。
     * @param page 頁面。
     * @return 標題。
     */
    private fun title(replay: HistoryBrowseReplayState, page: HistoryReplaySettlementPages.Page): Component = when (page) {
        is HistoryReplaySettlementPages.Page.RoundTotal -> Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SETTLEMENT_ROUND_END)
        is HistoryReplaySettlementPages.Page.Settlement -> {
            val drawn = transactionOutcomes(replay, page.transactionIndex).any { (type, outcome) ->
                type == HistoryFactTypeKeys.ROUND_COMPLETED && outcome.classification == RoundCompletionClassification.EXHAUSTIVE_DRAW.name
            }
            Component.translatable(if (drawn) MinecraftHistoryScreenKeys.REPLAY_SETTLEMENT_EXHAUSTIVE_DRAW else MinecraftHistoryScreenKeys.REPLAY_SETTLEMENT)
        }
    }

    /**
     * 一筆交易中帶結算的事實與種類。
     *
     * @param replay 目前回放。
     * @param index 交易索引。
     * @return 事實種類與結算。
     */
    private fun transactionOutcomes(replay: HistoryBrowseReplayState, index: Int): List<Pair<String, HistoryRoundOutcomeDto>> = replay.eventPages
        .flatMap { it.transactions }
        .firstOrNull { it.index == index }
        ?.facts
        ?.mapNotNull(::typedOutcome)
        .orEmpty()

    /**
     * 在標題後面畫出「◀ 2 / 4 ▶」換頁按鈕，並記下兩個按鈕的範圍。
     *
     * @param context 繪製上下文。
     * @param left 按鈕列左界。
     * @param top 按鈕列上界。
     * @param count 頁數。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     */
    private fun renderPageButtons(context: GuiGraphics, left: Int, top: Int, count: Int, mouseX: Int, mouseY: Int) {
        val previousWidth = textRenderer.width(PREVIOUS_PAGE)
        val label = "${page + 1} / $count"
        val labelLeft = left + previousWidth + PAGE_GAP
        val nextLeft = labelLeft + textRenderer.width(label) + PAGE_GAP
        val previous = HistoryScreenLayout.Bounds(left - PAGE_HIT_PADDING, top - PAGE_HIT_PADDING, previousWidth + PAGE_HIT_PADDING * 2, textRenderer.lineHeight + PAGE_HIT_PADDING * 2)
        val next = HistoryScreenLayout.Bounds(
            x = nextLeft - PAGE_HIT_PADDING,
            y = top - PAGE_HIT_PADDING,
            width = textRenderer.width(NEXT_PAGE) + PAGE_HIT_PADDING * 2,
            height = textRenderer.lineHeight + PAGE_HIT_PADDING * 2,
        )
        pageButtons = previous to next

        fun arrowColor(bounds: HistoryScreenLayout.Bounds, enabled: Boolean): Int = when {
            !enabled -> HistoryCardStyle.MUTED_COLOR
            bounds.contains(mouseX.toDouble(), mouseY.toDouble()) -> HistoryCardStyle.ACCENT_COLOR
            else -> HistoryCardStyle.TEXT_COLOR
        }
        context.drawString(textRenderer, PREVIOUS_PAGE, left, top, arrowColor(previous, page > 0))
        context.drawString(textRenderer, label, labelLeft, top, HistoryCardStyle.TEXT_COLOR)
        context.drawString(textRenderer, NEXT_PAGE, nextLeft, top, arrowColor(next, page < count - 1))
    }

    /**
     * 範圍是否包含指定座標。
     *
     * @param x 水平座標。
     * @param y 垂直座標。
     * @return 包含時為 true。
     */
    private fun HistoryScreenLayout.Bounds.contains(x: Double, y: Double): Boolean = x >= this.x && x < right && y >= this.y && y < bottom

    /**
     * 排好一頁的各列。
     *
     * @param replay 目前回放。
     * @param page 頁面。
     * @param contentWidth 內容寬度。
     * @return 各列。沒有結算時為空。
     */
    private fun rows(replay: HistoryBrowseReplayState, page: HistoryReplaySettlementPages.Page, contentWidth: Int): List<HistoryCardRow> {
        val key = Triple(replay.roundNumber, page, contentWidth)
        cache?.takeIf { it.first == key }?.let { return it.second }
        val builder = HistoryCardRowsBuilder(textRenderer, contentWidth)
        val state = replay.state
        when (page) {
            is HistoryReplaySettlementPages.Page.Settlement -> addSettlement(replay, page, builder)
            is HistoryReplaySettlementPages.Page.RoundTotal -> addRoundTotal(replay, page, builder)
        }
        val rows = builder.rows.filterNot { it is HistoryCardRow.StateLink }
        if (state != null) cache = key to rows
        return rows
    }

    /**
     * 整局合計：每位玩家的最後分數、整局的分數變化與依先後接起的收付。
     *
     * @param replay 目前回放。
     * @param page 合計頁。
     * @param builder 卡片內容。
     */
    private fun addRoundTotal(replay: HistoryBrowseReplayState, page: HistoryReplaySettlementPages.Page.RoundTotal, builder: HistoryCardRowsBuilder) {
        val segments = page.transactionIndices.mapNotNull { index ->
            val outcomes = transactionOutcomes(replay, index)
            val (type, outcome) = outcomes.firstOrNull { it.first == HistoryFactTypeKeys.WIN_SETTLED }
                ?: outcomes.firstOrNull { it.first == HistoryFactTypeKeys.ROUND_COMPLETED }
                ?: return@mapNotNull null
            outcome to HistoryReplaySettlementPages.Segment(
                scoreChanges = outcome.scoreChangesBySeat,
                reasons = outcome.paymentReasonsBySeat,
                win = type == HistoryFactTypeKeys.WIN_SETTLED,
                tsumo = outcome.responsibleSeats.isEmpty(),
            )
        }
        val finalScores = segments.lastOrNull()?.first?.scoresBySeat.orEmpty()
        // 整段的實際分數變化：最後的分數減去第一筆結算之前的分數，包含結算之間的即時收付。
        val first = segments.firstOrNull()?.first
        val spanChanges = first?.let { outcome ->
            finalScores.mapValues { (seat, score) -> score - ((outcome.scoresBySeat[seat] ?: score) - (outcome.scoreChangesBySeat[seat] ?: 0)) }
        }
        outcomeRows.addRoundTotal(
            builder = builder,
            totals = HistoryReplaySettlementPages.roundTotal(segments.map { it.second }, paymentReasonIds(replay), spanChanges),
            scores = finalScores,
            actorText = actorText,
            participant = participant,
        )
    }

    /**
     * 一筆交易中的結算。
     *
     * @param replay 目前回放。
     * @param page 結算頁。
     * @param builder 卡片內容。
     */
    private fun addSettlement(replay: HistoryBrowseReplayState, page: HistoryReplaySettlementPages.Page.Settlement, builder: HistoryCardRowsBuilder) {
        val index = page.transactionIndex
        val facts = outcomeFacts(replay, index)
        val ruleId = session.controller.state.value.summary?.detail?.summary?.ruleId
        val state = replay.state
        facts.forEach { fact ->
            val saved = when (val source = fact.source) {
                is HistoryReplayFactDto.Completion -> source.outcome
                is HistoryReplayFactDto.RuleEffect -> source.outcome
                else -> null
            }
            outcomeRows.add(
                builder = builder,
                outcome = checkNotNull(fact.outcome),
                savedOutcome = saved,
                ruleId = ruleId,
                transactionIndex = index,
                actorText = actorText,
                participant = participant,
                winningHand = { state?.let { HistoryWinningHandSource.Ready(it) } ?: HistoryWinningHandSource.Loading },
            )
        }
    }

    /** 卡片的尺寸與配色。 */
    private companion object {
        /** 卡片與場景邊緣的距離。 */
        const val MARGIN = 8

        /** 卡片內距。 */
        const val PADDING = 6

        /** 卡片標題列的高度。 */
        const val TITLE_HEIGHT = 14

        /** 卡片最大寬度。 */
        const val MAX_WIDTH = 340

        /** 卡片最多佔場景高度的比例。 */
        const val MAX_HEIGHT_RATIO = 0.6

        /** 滾輪一格捲動的列數。 */
        const val SCROLL_LINES = 3

        /** 捲軸左右可點擊的額外範圍。 */
        const val SCROLLBAR_HIT_PADDING = 2

        /** 換頁按鈕與標題、頁碼之間的距離。 */
        const val PAGE_GAP = 6

        /** 換頁按鈕上下左右可點擊的額外範圍。 */
        const val PAGE_HIT_PADDING = 3

        /** 上一頁按鈕。 */
        const val PREVIOUS_PAGE = "◀"

        /** 下一頁按鈕。 */
        const val NEXT_PAGE = "▶"

        /** 卡片背景。 */
        const val BACKGROUND = 0xC0202020.toInt()
    }
}
