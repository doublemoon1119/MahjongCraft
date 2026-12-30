package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ButtonRowLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.PixelScrollViewport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryPageFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout.Bounds

/**
 * 對局數據畫面的版面：標題下方的工具列、可捲動的卡片與底部按鈕列。
 *
 * - 內容寬度、底部四格與捲軸位置沿用 [HistoryPageFrame]。
 * - 工具列由左到右為「規則」「範圍」「對手」的標籤與選擇按鈕，重新整理靠右。寬度放不下時改排兩列：第一列為規則與重新整理，
 *   第二列為範圍與對手。
 * - 卡片由上到下為玩家、三個主要數字、名次比例與最近名次、近期最大和牌、詳細資訊、和牌條目達成次數。名次比例與最近名次在內容夠寬時並排。
 * - 玩家卡片右側放公開範圍與查看其他玩家；內容較窄時移到名稱下方的第二列。有徽章時排在最下方。
 * - 卡片位置以內容上界為 0 計算，繪製時扣掉捲動偏移。
 * - 純資料，不依賴任何 Minecraft 型別。文字寬度由呼叫端量好傳入。
 *
 * @property windowWidth 目前視窗寬度。
 * @property windowHeight 目前視窗高度。
 * @property ruleLabelWidth 「規則」標籤的文字寬度。
 * @property periodLabelWidth 「範圍」標籤的文字寬度。
 * @property humansLabelWidth 「對手」標籤的文字寬度。
 * @property visibilityLabelWidth 「公開範圍」標籤的文字寬度。玩家卡片沒有公開範圍與查看其他玩家時為 null。
 * @property hasStatus 工具列下方是否有一行狀態文字。
 * @property rankCount 名次比例的列數。
 * @property detailCount 詳細資訊的項目數。
 * @property winTilesHeight 近期最大和牌的牌列高度。沒有牌列時為 0。
 * @property winLineCount 近期最大和牌的文字行數。
 * @property patternCount 展開後的和牌條目數。收合時為 0，規則不累計和牌條目時為 null。
 * @property badgeCount 徽章數。
 * @property badgesExpanded 是否展開全部徽章。
 */
internal data class PlayerStatisticsLayout(
    val windowWidth: Int,
    val windowHeight: Int,
    val ruleLabelWidth: Int,
    val periodLabelWidth: Int,
    val humansLabelWidth: Int,
    val visibilityLabelWidth: Int?,
    val hasStatus: Boolean,
    val rankCount: Int,
    val detailCount: Int,
    val winTilesHeight: Int,
    val winLineCount: Int,
    val patternCount: Int?,
    val badgeCount: Int,
    val badgesExpanded: Boolean,
) : PixelScrollViewport {
    /** 內容寬度、底部按鈕列與捲軸位置。 */
    val frame: HistoryPageFrame = HistoryPageFrame(windowWidth = windowWidth, windowHeight = windowHeight)

    /** 排成一列時，規則選擇器以外的內容佔用後剩下的寬度。 */
    private val ruleRoom: Int = frame.contentWidth - ruleLabelWidth - periodLabelWidth - humansLabelWidth - LABEL_GAP * SELECTOR_COUNT - PERIOD_WIDTH - HUMANS_WIDTH -
        GROUP_GAP * SELECTOR_COUNT - REFRESH_WIDTH

    /** 工具列是否排成一列。 */
    val singleRowToolbar: Boolean = ruleRoom >= RULE_WIDTH

    /** 重新整理按鈕。 */
    val refresh: Bounds = Bounds(x = frame.contentRight - REFRESH_WIDTH, y = TOOLBAR_TOP, width = REFRESH_WIDTH, height = BUTTON_HEIGHT)

    /** 「規則」標籤的左界。 */
    val ruleLabelX: Int = frame.contentLeft

    /** 規則選擇器。 */
    val rule: Bounds = selector(
        left = ruleLabelX + ruleLabelWidth + LABEL_GAP,
        top = TOOLBAR_TOP,
        singleRowWidth = ruleRoom,
        twoRowRight = refresh.x - GROUP_GAP,
    )

    /** 「範圍」標籤的左界。 */
    val periodLabelX: Int = if (singleRowToolbar) rule.right + GROUP_GAP else frame.contentLeft

    /** 第二組選擇器所在的列。 */
    private val secondTop: Int = if (singleRowToolbar) TOOLBAR_TOP else TOOLBAR_TOP + BUTTON_HEIGHT + ROW_GAP

    /** 兩列工具列中每一欄的寬度。 */
    private val columnWidth: Int = (frame.contentWidth - GROUP_GAP) / 2

    /** 對局範圍按鈕。 */
    val period: Bounds = selector(
        left = periodLabelX + periodLabelWidth + LABEL_GAP,
        top = secondTop,
        singleRowWidth = PERIOD_WIDTH,
        twoRowRight = frame.contentLeft + columnWidth,
    )

    /** 「對手」標籤的左界。 */
    val humansLabelX: Int = if (singleRowToolbar) period.right + GROUP_GAP else frame.contentRight - columnWidth

    /** 對手篩選按鈕。 */
    val humans: Bounds = selector(
        left = humansLabelX + humansLabelWidth + LABEL_GAP,
        top = secondTop,
        singleRowWidth = HUMANS_WIDTH,
        twoRowRight = frame.contentRight,
    )

    /** 工具列下方狀態文字的 Y 座標。 */
    val statusY: Int = humans.bottom + STATUS_GAP

    override val contentTop: Int = (humans.bottom + if (hasStatus) STATUS_HEIGHT else CARD_GAP).coerceAtMost(frame.footerTop)

    /** 捲動內容下界。 */
    val contentBottom: Int = (frame.footerTop - HistoryPageFrame.FOOTER_GAP).coerceAtLeast(contentTop)

    override val contentHeight: Int get() = contentBottom - contentTop

    /** 名次比例與最近名次是否並排。 */
    val ranksBesideRecent: Boolean = frame.contentWidth >= SIDE_BY_SIDE_WIDTH

    /** 玩家卡片的公開範圍與查看其他玩家是否在名稱下方另起一列。 */
    private val hasPlayerControlRow: Boolean = visibilityLabelWidth != null && !ranksBesideRecent

    /** 玩家卡片中徽章以外的高度。 */
    private val playerBaseHeight: Int = if (hasPlayerControlRow) PLAYER_HEIGHT + BUTTON_HEIGHT + ROW_GAP else PLAYER_HEIGHT

    /** 徽章的排列，以內容上界為 0。 */
    val badges: StatisticsBadgeRow = StatisticsBadgeRow(
        left = frame.contentLeft + CARD_PADDING,
        top = playerBaseHeight - BADGE_OVERLAP,
        width = frame.contentWidth - CARD_PADDING * 2,
        count = badgeCount,
        expanded = badgesExpanded,
    )

    /** 玩家卡片。 */
    val player: Bounds = card(top = 0, height = if (badgeCount > 0) badges.top + badges.height + CARD_PADDING else playerBaseHeight)

    /** 玩家卡片中按鈕的上界，以內容上界為 0。 */
    private val playerControlTop: Int = if (hasPlayerControlRow) PLAYER_HEIGHT - ROW_GAP / 2 else (PLAYER_HEIGHT - BUTTON_HEIGHT) / 2

    /** 查看其他玩家按鈕，以內容上界為 0。 */
    val browse: Bounds = Bounds(x = player.right - CARD_PADDING - BROWSE_WIDTH, y = playerControlTop, width = BROWSE_WIDTH, height = BUTTON_HEIGHT)

    /** 公開範圍按鈕，以內容上界為 0。 */
    val visibility: Bounds = Bounds(x = browse.x - GROUP_GAP - VISIBILITY_WIDTH, y = playerControlTop, width = VISIBILITY_WIDTH, height = BUTTON_HEIGHT)

    /** 「公開範圍」標籤的左界。 */
    val visibilityLabelX: Int = visibility.x - LABEL_GAP - (visibilityLabelWidth ?: 0)

    /** 玩家卡片中文字可以使用的右界。 */
    val playerTextRight: Int = if (visibilityLabelWidth == null || hasPlayerControlRow) player.right - CARD_PADDING else visibilityLabelX - GROUP_GAP

    /** 主要數字卡片。 */
    val headline: Bounds = card(top = player.bottom + CARD_GAP, height = HEADLINE_HEIGHT)

    /** 名次比例與最近名次卡片的寬度與左界。 */
    private val rankCards = ButtonRowLayout(left = frame.contentLeft, width = frame.contentWidth.coerceAtLeast(CARD_GAP + 2), buttonCount = 2, gap = CARD_GAP)

    /** 名次比例卡片。 */
    val ranks: Bounds = Bounds(
        x = frame.contentLeft,
        y = headline.bottom + CARD_GAP,
        width = if (ranksBesideRecent) rankCards.buttonWidth(0) else frame.contentWidth,
        height = CARD_PADDING * 2 + HEADING_HEIGHT + rankCount * RANK_ROW_HEIGHT,
    )

    /** 最近名次卡片。 */
    val recent: Bounds = if (ranksBesideRecent) {
        Bounds(x = rankCards.buttonX(1), y = ranks.y, width = rankCards.buttonWidth(1), height = ranks.height)
    } else {
        card(top = ranks.bottom + CARD_GAP, height = ranks.height)
    }

    /** 近期最大和牌卡片。 */
    val win: Bounds = card(
        top = recent.bottom + CARD_GAP,
        height = CARD_PADDING * 2 + HEADING_HEIGHT + (if (winTilesHeight > 0) winTilesHeight + WIN_TILES_GAP else 0) + winLineCount * WIN_LINE_HEIGHT,
    )

    /** 近期最大和牌的牌列上界，以內容上界為 0。 */
    val winTilesY: Int = win.y + CARD_PADDING + HEADING_HEIGHT

    /** 近期最大和牌的第一行文字，以內容上界為 0。 */
    val winTextY: Int = winTilesY + if (winTilesHeight > 0) winTilesHeight + WIN_TILES_GAP else 0

    /** 詳細資訊每列的項目數。 */
    val detailColumns: Int = if (ranksBesideRecent) DETAIL_COLUMNS else NARROW_DETAIL_COLUMNS

    /** 詳細資訊卡片。 */
    val details: Bounds = card(top = win.bottom + CARD_GAP, height = CARD_PADDING * 2 + HEADING_HEIGHT + rowCount(detailCount) * DETAIL_ROW_HEIGHT)

    /** 和牌條目達成次數卡片。收合時只有標題。規則不累計和牌條目時為 null。 */
    val patterns: Bounds? = patternCount?.let { count ->
        card(top = details.bottom + CARD_GAP, height = PATTERNS_HEADER_HEIGHT + if (count > 0) rowCount(count) * DETAIL_ROW_HEIGHT + CARD_PADDING else 0)
    }

    /** 和牌條目達成次數卡片中可以點擊展開或收合的標題列。 */
    val patternsHeader: Bounds? = patterns?.copy(height = PATTERNS_HEADER_HEIGHT)

    /** 全部卡片的高度。 */
    val cardsHeight: Int = (patterns ?: details).bottom

    /** 最近名次圖中畫線的範圍：左側留給名次、下方留給時間方向。 */
    val chart: Bounds = Bounds(
        x = recent.x + CARD_PADDING + CHART_LABEL_WIDTH,
        y = recent.y + CARD_PADDING + HEADING_HEIGHT,
        width = recent.width - CARD_PADDING * 2 - CHART_LABEL_WIDTH - CHART_POINT_RADIUS,
        height = recent.height - CARD_PADDING * 2 - HEADING_HEIGHT - CHART_CAPTION_HEIGHT,
    )

    /** 工具列標籤文字與按鈕上緣的距離。 */
    val labelInset: Int = (BUTTON_HEIGHT - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2

    /**
     * 選擇按鈕的範圍。排成兩列時延伸到 [twoRowRight]。
     *
     * @param left 按鈕左界。
     * @param top 按鈕上界。
     * @param singleRowWidth 排成一列時的寬度。
     * @param twoRowRight 排成兩列時的右界。
     * @return 按鈕範圍。
     */
    private fun selector(left: Int, top: Int, singleRowWidth: Int, twoRowRight: Int): Bounds = Bounds(
        x = left,
        y = top,
        width = if (singleRowToolbar) singleRowWidth else (twoRowRight - left).coerceAtLeast(1),
        height = BUTTON_HEIGHT,
    )

    /**
     * 與內容同寬的卡片。
     *
     * @param top 上界，以內容上界為 0。
     * @param height 高度。
     * @return 卡片範圍。
     */
    private fun card(top: Int, height: Int): Bounds = Bounds(x = frame.contentLeft, y = top, width = frame.contentWidth, height = height)

    /**
     * 一個主要數字的範圍。
     *
     * @param index 由左到右的順序，從 0 開始。
     * @return 這一格的範圍。
     */
    fun headline(index: Int): Bounds {
        val width = headline.width / HEADLINE_COUNT
        return Bounds(x = headline.x + index * width, y = headline.y, width = width, height = headline.height)
    }

    /**
     * 名次比例一列的範圍。
     *
     * @param rank 名次，從 1 開始。
     * @return 這一列的範圍。
     */
    fun rankRow(rank: Int): Bounds = Bounds(
        x = ranks.x + CARD_PADDING,
        y = ranks.y + CARD_PADDING + HEADING_HEIGHT + (rank - 1) * RANK_ROW_HEIGHT,
        width = ranks.width - CARD_PADDING * 2,
        height = RANK_ROW_HEIGHT,
    )

    /**
     * 最近名次圖中一場的中心位置。最近一場固定在右界，場數較少時左側留空。
     *
     * @param age 由近到遠的順序，從 0 開始。
     * @return 水平座標。
     */
    fun chartX(age: Int): Int = chart.right - age * chart.width / (RECENT_COUNT - 1)

    /**
     * 最近名次圖中一個名次的中心位置，第一名在最上方。
     *
     * @param rank 名次，從 1 開始。
     * @return 垂直座標，以內容上界為 0。
     */
    fun chartY(rank: Int): Int = chart.y + CHART_POINT_RADIUS + (rank - 1) * (chart.height - CHART_POINT_RADIUS * 2) / (rankCount - 1).coerceAtLeast(1)

    /**
     * 詳細資訊一個項目的範圍。
     *
     * @param index 由左到右、由上到下的順序，從 0 開始。
     * @return 這一項的範圍。
     */
    fun detail(index: Int): Bounds = cell(details, top = details.y + CARD_PADDING + HEADING_HEIGHT, index = index)

    /**
     * 一個和牌條目的範圍。
     *
     * @param index 由左到右、由上到下的順序，從 0 開始。
     * @return 這一項的範圍。沒有和牌條目卡片時為 null。
     */
    fun pattern(index: Int): Bounds? = patterns?.let { cell(it, top = it.y + PATTERNS_HEADER_HEIGHT, index = index) }

    /** 分欄排列 [count] 項需要的列數。 */
    private fun rowCount(count: Int): Int = (count + detailColumns - 1) / detailColumns

    /**
     * 卡片中分欄排列的一項的範圍。
     *
     * @param card 所在的卡片。
     * @param top 第一列的上界。
     * @param index 由左到右、由上到下的順序，從 0 開始。
     * @return 這一項的範圍。
     */
    private fun cell(card: Bounds, top: Int, index: Int): Bounds {
        val columns = ButtonRowLayout(
            left = card.x + CARD_PADDING,
            width = (card.width - CARD_PADDING * 2).coerceAtLeast(DETAIL_COLUMN_GAP * detailColumns),
            buttonCount = detailColumns,
            gap = DETAIL_COLUMN_GAP,
        )
        return Bounds(
            x = columns.buttonX(index % detailColumns),
            y = top + index / detailColumns * DETAIL_ROW_HEIGHT,
            width = columns.buttonWidth(index % detailColumns),
            height = DETAIL_ROW_HEIGHT,
        )
    }

    internal companion object {
        /** 工具列第一列的上界。 */
        const val TOOLBAR_TOP: Int = FormScreenLayout.TITLE_BOTTOM

        /** 按鈕高度。 */
        const val BUTTON_HEIGHT: Int = FormScreenLayout.BUTTON_HEIGHT

        /** 工具列的選擇按鈕數：規則、範圍與對手。 */
        const val SELECTOR_COUNT: Int = 3

        /** 單列工具列中規則選擇器至少需要的寬度。剩下的寬度也給它。 */
        const val RULE_WIDTH: Int = 96

        /** 單列工具列中範圍按鈕的寬度。 */
        const val PERIOD_WIDTH: Int = 70

        /** 單列工具列中對手按鈕的寬度。 */
        const val HUMANS_WIDTH: Int = 70

        /** 重新整理按鈕的寬度。 */
        const val REFRESH_WIDTH: Int = 52

        /** 公開範圍按鈕的寬度。 */
        const val VISIBILITY_WIDTH: Int = 60

        /** 查看其他玩家按鈕的寬度。 */
        const val BROWSE_WIDTH: Int = 80

        /** 標籤與按鈕之間的距離。 */
        const val LABEL_GAP: Int = 6

        /** 工具列各組之間的距離。 */
        const val GROUP_GAP: Int = 8

        /** 兩列工具列之間的距離。 */
        const val ROW_GAP: Int = 4

        /** 工具列與狀態文字之間的距離。 */
        const val STATUS_GAP: Int = 3

        /** 工具列與卡片之間保留給狀態文字的高度。 */
        const val STATUS_HEIGHT: Int = 14

        /** 卡片內容與邊緣的距離。 */
        const val CARD_PADDING: Int = 6

        /** 卡片之間的距離。 */
        const val CARD_GAP: Int = 4

        /** 卡片標題佔的高度。 */
        const val HEADING_HEIGHT: Int = 14

        /** 玩家卡片的高度。 */
        const val PLAYER_HEIGHT: Int = 36

        /** 徽章往上佔用玩家卡片下方留白的高度。 */
        const val BADGE_OVERLAP: Int = 2

        /** 玩家頭像的邊長。 */
        const val FACE_SIZE: Int = 24

        /** 主要數字的個數。 */
        const val HEADLINE_COUNT: Int = 3

        /** 主要數字卡片的高度。 */
        const val HEADLINE_HEIGHT: Int = 40

        /** 名次比例與最近名次並排所需的內容寬度。 */
        const val SIDE_BY_SIDE_WIDTH: Int = 370

        /** 名次比例一列的高度。 */
        const val RANK_ROW_HEIGHT: Int = 14

        /** 最近名次圖的場數。 */
        const val RECENT_COUNT: Int = 10

        /** 最近名次圖左側名次文字的寬度。 */
        const val CHART_LABEL_WIDTH: Int = 14

        /** 最近名次圖下方時間方向文字的高度。 */
        const val CHART_CAPTION_HEIGHT: Int = 10

        /** 最近名次圖中圓點的半徑。 */
        const val CHART_POINT_RADIUS: Int = 2

        /** 近期最大和牌的牌列最大高度。 */
        const val WIN_TILE_HEIGHT: Int = 24

        /** 近期最大和牌的牌列與文字之間的距離。 */
        const val WIN_TILES_GAP: Int = 5

        /** 近期最大和牌的文字行高。 */
        const val WIN_LINE_HEIGHT: Int = 10

        /** 和牌條目達成次數標題列的高度。 */
        const val PATTERNS_HEADER_HEIGHT: Int = 20

        /** 詳細資訊每列的項目數。 */
        const val DETAIL_COLUMNS: Int = 3

        /** 內容較窄時詳細資訊每列的項目數。 */
        const val NARROW_DETAIL_COLUMNS: Int = 2

        /** 詳細資訊一列的高度。 */
        const val DETAIL_ROW_HEIGHT: Int = 13

        /** 詳細資訊各欄之間的距離。 */
        const val DETAIL_COLUMN_GAP: Int = 14
    }
}
