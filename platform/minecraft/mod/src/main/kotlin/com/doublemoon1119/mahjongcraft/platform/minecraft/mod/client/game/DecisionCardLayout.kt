package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.hudCoordinate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ClaimedTileMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.HorizontalScrollLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.HorizontalScrollThumb

/**
 * 一個矩形版位。
 *
 * @property x 左界。
 * @property y 上界。
 * @property width 寬度。
 * @property height 高度。
 */
internal data class DecisionBounds(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

/**
 * 單一操作卡片會影響版面的特徵。
 *
 * @property previewTileCount 卡片內的預覽牌張數。
 * @property hasClaimedTileMarker 是否需要在某張預覽牌上方保留鳴牌指標的高度。
 * @property bodyLineCount 卡片中央說明換行後的行數。
 * @property hintLineCount 按鈕附近提示換行後的行數。
 */
internal data class DecisionCard(
    val previewTileCount: Int,
    val hasClaimedTileMarker: Boolean,
    val bodyLineCount: Int = 0,
    val hintLineCount: Int = 0,
)

/**
 * 操作介面的版面幾何。
 *
 * - 卡片排成固定單列，寬度不足時水平捲動。
 * - 面板與觸發牌構成一個整體群組，垂直位置由玩家在 HUD 編輯器調整的比例決定。
 * - 倒數畫在面板標題列左側、與標題文字同一列（見 [headerTextTop]），與右側的跳過按鈕相對。
 * - 卡片說明固定在面板外緣、對齊被指著的卡片，不覆蓋任何卡片。
 *
 * 這個類別不依賴 `Screen` 或 `GuiGraphics`：
 *
 * - 畫面尺寸、玩家設定的位置比例，以及需要量測的文字寬度（面板標題、觸發文字換行結果與倒數）都由呼叫端傳入。
 * - 捲動量每幀變動，由需要它的方法接收，不進建構子。
 *
 * @property screenWidth 目前 GUI scaled 畫面寬度。
 * @property screenHeight 目前 GUI scaled 畫面高度。
 * @property cards 由左至右的卡片特徵。空清單時仍保留一列最小高度。
 * @property headerTextWidth 面板標題的實際像素寬度。
 * @property triggerLineCount 觸發文字換行後的行數。沒有觸發文字時為 0。
 * @property triggerTextWidth 觸發文字最寬一行的像素寬度。沒有觸發文字時為 0。
 * @property hasTriggerTile 是否有觸發牌需要在主面板上方保留空間。
 * @property panelRatioY 玩家設定的操作群組垂直位置比例。
 * @property timerWidth 標題列左側為倒數保留的寬度。呼叫端傳入本次決策出現過的最大倒數寬度，讓面板不隨秒數縮放。
 */
internal data class DecisionCardLayout(
    val screenWidth: Int,
    val screenHeight: Int,
    val cards: List<DecisionCard>,
    val headerTextWidth: Int,
    val triggerLineCount: Int,
    val triggerTextWidth: Int,
    val hasTriggerTile: Boolean,
    val panelRatioY: Double,
    val timerWidth: Int,
) {
    /**
     * 單一卡片的寬度。預覽牌不多時維持緊湊，牌多時優先橫向擴張到畫面允許的上限。
     *
     * @param card 要計算寬度的卡片特徵。
     * @return 卡片寬度。
     */
    fun cardWidth(card: DecisionCard): Int {
        if (card.bodyLineCount > 0 || card.hintLineCount > 0) {
            val available = (screenWidth - SCREEN_MARGIN * 2 - PANEL_PADDING * 2).coerceAtLeast(CARD_WIDTH)
            val previewWidth = CARD_PADDING * 2 +
                card.previewTileCount * (PREVIEW_TILE_WIDTH + PREVIEW_TILE_GAP) - PREVIEW_TILE_GAP
            return maxOf(TEXT_CARD_WIDTH, previewWidth).coerceAtMost(available)
        }
        if (card.previewTileCount <= COMPACT_PREVIEW_TILE_COUNT) return CARD_WIDTH
        val desired = CARD_PADDING * 2 +
            card.previewTileCount * PREVIEW_TILE_WIDTH +
            (card.previewTileCount - 1).coerceAtLeast(0) * PREVIEW_TILE_GAP
        return desired.coerceIn(CARD_WIDTH, (screenWidth - SCREEN_MARGIN * 2 - PANEL_PADDING * 2).coerceAtLeast(CARD_WIDTH))
    }

    /**
     * 單一卡片的高度。預覽牌只有在卡片寬度不足時才換行。
     *
     * @param card 要計算高度的卡片特徵。
     * @return 卡片高度。
     */
    fun cardHeight(card: DecisionCard): Int {
        val columns = previewColumns(cardWidth(card))
        val tileRows = (card.previewTileCount + columns - 1) / columns
        val previewHeight = tileRows * PREVIEW_TILE_HEIGHT + (tileRows - 1).coerceAtLeast(0) * PREVIEW_TILE_GAP
        val markerHeight = if (card.hasClaimedTileMarker) ClaimedTileMarker.height + ClaimedTileMarker.GAP else 0
        val textHeight = textHeight(card)
        val textGap = if (textHeight > 0) {
            TEXT_BUTTON_GAP + if (tileRows > 0) PREVIEW_TEXT_GAP else 0
        } else {
            0
        }
        return maxOf(
            a = MIN_CARD_HEIGHT,
            b = CARD_PADDING * 2 + markerHeight + previewHeight + textGap + textHeight + BUTTON_HEIGHT,
        )
    }

    /**
     * 計算卡片文字所需高度。
     *
     * @param card 已量測換行行數的卡片。
     * @return 中央說明、補充提示與兩者間距的總高度。
     */
    fun textHeight(card: DecisionCard): Int = card.bodyLineCount * TEXT_LINE_HEIGHT +
        card.hintLineCount * TEXT_LINE_HEIGHT +
        if (card.bodyLineCount > 0 && card.hintLineCount > 0) TEXT_SECTION_GAP else 0

    /**
     * 計算中央說明的上界。
     *
     * @param placement 卡片範圍。
     * @param card 已量測換行行數的卡片。
     * @return 文字區上界。
     */
    fun bodyTextTop(placement: DecisionBounds, card: DecisionCard): Int {
        val button = cardButtonBounds(placement)
        val bottom = button.y - TEXT_BUTTON_GAP
        val top = placement.y + CARD_PADDING
        return if (card.previewTileCount == 0) {
            top + ((bottom - top - textHeight(card)) / 2).coerceAtLeast(0)
        } else {
            bottom - textHeight(card)
        }
    }

    /**
     * 計算補充提示的上界。
     *
     * @param placement 卡片範圍。
     * @param card 已量測換行行數的卡片。
     * @return 按鈕上方的提示上界。
     */
    fun hintTextTop(placement: DecisionBounds, card: DecisionCard): Int = cardButtonBounds(placement).y - TEXT_BUTTON_GAP - card.hintLineCount * TEXT_LINE_HEIGHT

    /**
     * 指定寬度的卡片一列可容納的預覽牌數。
     *
     * @param cardWidth 卡片寬度。
     * @return 每列可容納的預覽牌數，至少為一。
     */
    fun previewColumns(cardWidth: Int): Int = ((cardWidth - CARD_PADDING * 2 + PREVIEW_TILE_GAP) / (PREVIEW_TILE_WIDTH + PREVIEW_TILE_GAP)).coerceAtLeast(1)

    /** 卡片列的高度，取最高的一張。 */
    val rowHeight: Int
        get() = cards.maxOfOrNull(::cardHeight) ?: MIN_CARD_HEIGHT

    /** 全部卡片與間距所需的內容寬度。 */
    val contentWidth: Int
        get() = cards.sumOf(::cardWidth) + (cards.size - 1).coerceAtLeast(0) * CARD_GAP

    /** 內容是否超出可見寬度，決定是否需要 scrollbar。 */
    val hasOverflow: Boolean
        get() = contentWidth > viewportWidth

    /** 操作卡列的水平捲動幾何。 */
    private val scroll: HorizontalScrollLayout
        get() = HorizontalScrollLayout(
            viewportLeft = viewportLeft,
            viewportWidth = viewportWidth,
            contentWidth = contentWidth,
            minimumThumbWidth = MIN_SCROLLBAR_THUMB_WIDTH,
        )

    /** 可捲動的最大距離。 */
    val maximumScroll: Double
        get() = scroll.maximumScroll

    /** 面板寬度。內容可容納時收合，溢出時使用整個安全畫面寬度。 */
    val panelWidth: Int
        get() {
            val cardsWidth = contentWidth + PANEL_PADDING * 2
            val headerWidth = headerTextWidth + headerSideWidth * 2 + PANEL_PADDING * 2
            return maxOf(cardsWidth, headerWidth).coerceAtMost((screenWidth - SCREEN_MARGIN * 2).coerceAtLeast(1))
        }

    /** 標題列兩側各自保留的寬度，左側放倒數、右側放跳過按鈕。標題置中於兩者之間。 */
    val headerSideWidth: Int
        get() = maxOf(HEADER_SIDE_WIDTH, timerWidth)

    /** 面板左界。 */
    val panelLeft: Int
        get() = (screenWidth - panelWidth) / 2

    /** 面板右界。 */
    val panelRight: Int
        get() = (screenWidth + panelWidth) / 2

    /** 面板高度。選項數量只增加內容寬度，不增加高度。 */
    val panelHeight: Int
        get() = PANEL_PADDING * 2 + HEADER_HEIGHT + rowHeight + if (hasOverflow) SCROLLBAR_GAP + SCROLLBAR_HEIGHT else 0

    /** 觸發牌面板存在時，主面板上方保留的完整高度與間距。 */
    val triggerAreaHeight: Int
        get() = if (hasTriggerTile) TRIGGER_PADDING * 2 + triggerTextHeight + PREVIEW_TILE_HEIGHT + PANEL_GAP else 0

    /** 面板與觸發牌形成的完整群組高度。 */
    val groupHeight: Int
        get() = triggerAreaHeight + panelHeight

    /** 完整群組的上界。 */
    val groupTop: Int
        get() = hudCoordinate(panelRatioY, screenHeight, groupHeight)

    /** 主面板上界。 */
    val panelTop: Int
        get() = groupTop + triggerAreaHeight

    /** 主面板下界。 */
    val panelBottom: Int
        get() = panelTop + panelHeight

    /**
     * 標題文字的上緣。在 header 的按鈕高度內垂直置中。
     *
     * @param fontHeight 字型高度。
     * @return 標題文字上緣座標。
     */
    fun headerTextTop(fontHeight: Int): Int = panelTop + PANEL_PADDING + (BUTTON_HEIGHT - fontHeight) / 2

    /** 卡片列上界。 */
    val cardTop: Int
        get() = panelTop + PANEL_PADDING + HEADER_HEIGHT

    /** 卡片列下界。 */
    val cardBottom: Int
        get() = cardTop + rowHeight

    /** 可捲動 viewport 的左界。 */
    val viewportLeft: Int
        get() = panelLeft + PANEL_PADDING

    /** 可捲動 viewport 的右界。 */
    val viewportRight: Int
        get() = panelRight - PANEL_PADDING

    /** 可捲動 viewport 的可見寬度。 */
    val viewportWidth: Int
        get() = viewportRight - viewportLeft

    /** Scrollbar track 的上界。 */
    val scrollbarTop: Int
        get() = cardBottom + SCROLLBAR_GAP

    /** 倒數的左界，位於標題列左側。 */
    val timerLeft: Int
        get() = panelLeft + PANEL_PADDING

    /** 跳過按鈕的版位。 */
    val skipButtonBounds: DecisionBounds
        get() = DecisionBounds(
            x = panelRight - SKIP_BUTTON_WIDTH - PANEL_PADDING,
            y = panelTop + PANEL_PADDING,
            width = SKIP_BUTTON_WIDTH,
            height = BUTTON_HEIGHT,
        )

    /**
     * 全部卡片排成單列後的版位。內容未溢出時置中，溢出時套用捲動 offset。
     *
     * @param scroll 目前水平捲動量。
     * @return 依內容順序排列的卡片範圍。
     */
    fun cardPlacements(scroll: Double): List<DecisionBounds> {
        var x = if (hasOverflow) viewportLeft - scroll.toInt() else viewportLeft + (viewportWidth - contentWidth) / 2
        return cards.map { card ->
            val width = cardWidth(card)
            DecisionBounds(x, cardTop, width, rowHeight).also { x += width + CARD_GAP }
        }
    }

    /**
     * 卡片內動作按鈕的版位。
     *
     * @param placement 卡片範圍。
     * @return 卡片內按鈕範圍。
     */
    fun cardButtonBounds(placement: DecisionBounds): DecisionBounds = DecisionBounds(
        x = placement.x + CARD_PADDING,
        y = placement.y + placement.height - BUTTON_HEIGHT - CARD_PADDING,
        width = placement.width - CARD_PADDING * 2,
        height = BUTTON_HEIGHT,
    )

    /**
     * 卡片內預覽牌由左至右、由上而下的座標。每一列各自水平置中。
     *
     * @param placement 卡片範圍。
     * @param tileCount 預覽牌數量。小於等於零時回傳空清單。
     * @param card 已量測文字行數的卡片。null 時只保留預覽牌與按鈕的間距。
     * @return 各張預覽牌的畫面範圍。
     */
    fun previewTilePlacements(placement: DecisionBounds, tileCount: Int, card: DecisionCard? = null): List<DecisionBounds> {
        if (tileCount <= 0) return emptyList()
        val columns = previewColumns(placement.width)
        val rows = (tileCount + columns - 1) / columns
        val previewHeight = rows * PREVIEW_TILE_HEIGHT + (rows - 1) * PREVIEW_TILE_GAP
        val textHeight = card?.let(::textHeight) ?: 0
        val textGap = if (textHeight > 0) PREVIEW_TEXT_GAP + TEXT_BUTTON_GAP else TILE_BUTTON_GAP
        val previewTop = cardButtonBounds(placement).y - textHeight - textGap - previewHeight
        return List(tileCount) { index ->
            val row = index / columns
            val rowStart = row * columns
            val rowTileCount = minOf(rowStart + columns, tileCount) - rowStart
            val rowWidth = rowTileCount * PREVIEW_TILE_WIDTH + (rowTileCount - 1) * PREVIEW_TILE_GAP
            DecisionBounds(
                x = placement.x + (placement.width - rowWidth) / 2 + (index - rowStart) * (PREVIEW_TILE_WIDTH + PREVIEW_TILE_GAP),
                y = previewTop + row * (PREVIEW_TILE_HEIGHT + PREVIEW_TILE_GAP),
                width = PREVIEW_TILE_WIDTH,
                height = PREVIEW_TILE_HEIGHT,
            )
        }
    }

    /**
     * 鳴牌指標的上界，位於指定預覽牌的正上方。
     *
     * @param tile 預覽牌的範圍。
     * @return 指標上緣座標。
     */
    fun claimedTileMarkerTop(tile: DecisionBounds): Int = tile.y - ClaimedTileMarker.GAP - ClaimedTileMarker.height

    /**
     * 依可見比例縮放的 scrollbar thumb。
     *
     * @param scroll 目前水平捲動量。
     * @return 捲軸滑塊範圍。
     */
    fun scrollbarThumb(scroll: Double): HorizontalScrollThumb = this.scroll.thumb(scroll)

    /**
     * 將 thumb 左界換算回內容捲動量。
     *
     * @param thumbLeft 捲軸滑塊左界。
     * @param scroll 目前水平捲動量。
     * @return 對應的內容捲動量。
     */
    fun scrollFromThumbLeft(thumbLeft: Double, scroll: Double): Double = this.scroll.scrollFromThumbLeft(thumbLeft, scroll)

    /**
     * 依 thumb 拖曳位移計算新的捲動量。
     *
     * @param startScroll 拖曳開始時的內容捲動量。
     * @param pointerDelta 游標水平位移。
     * @return 限制在合法範圍內的新捲動量。
     */
    fun scrollFromDrag(startScroll: Double, pointerDelta: Double): Double = scroll.scrollFromDrag(startScroll, pointerDelta)

    /**
     * 依滾輪量計算新的捲動量。
     *
     * @param currentScroll 目前內容捲動量。
     * @param amount 滾輪位移量。
     * @return 限制在合法範圍內的新捲動量。
     */
    fun scrollFromWheel(currentScroll: Double, amount: Double): Double = scroll.scrollFromWheel(currentScroll, amount, SCROLL_STEP)

    /** 扣掉提示框外緣後可供說明換行的寬度。 */
    val descriptionTooltipWidth: Int get() = minOf(TOOLTIP_MAX_WIDTH, (screenWidth - TOOLTIP_FRAME * 2).coerceAtLeast(0))

    /** 扣掉提示框外緣後可供說明使用的高度。 */
    val descriptionTooltipHeight: Int get() = (screenHeight - TOOLTIP_FRAME * 2).coerceAtLeast(0)

    /**
     * 卡片說明 tooltip 內容區的左上角，[width]、[height] 為內容區尺寸（不含 tooltip 外框）。
     *
     * - 水平對齊 [card] 的中心，垂直放在面板上緣外側。上方放不下時改放面板下緣外側。
     * - 兩個方向都會限制在畫面內。畫面空間足夠時，說明留在卡片列外側。空間不足時以留在畫面內為優先。
     *
     * @param card 被指向的卡片範圍。
     * @param width tooltip 內容寬度，不含外框。
     * @param height tooltip 內容高度，不含外框。
     * @return tooltip 內容區的畫面範圍。
     */
    fun descriptionTooltipPosition(card: DecisionBounds, width: Int, height: Int): DecisionBounds {
        val above = panelTop - TOOLTIP_GAP - TOOLTIP_FRAME - height
        val y = if (above - TOOLTIP_FRAME >= 0) above else panelBottom + TOOLTIP_GAP + TOOLTIP_FRAME
        return DecisionBounds(
            x = (card.x + card.width / 2 - width / 2).coerceIn(TOOLTIP_FRAME, (screenWidth - TOOLTIP_FRAME - width).coerceAtLeast(TOOLTIP_FRAME)),
            y = y.coerceIn(TOOLTIP_FRAME, (screenHeight - TOOLTIP_FRAME - height).coerceAtLeast(TOOLTIP_FRAME)),
            width = width,
            height = height,
        )
    }

    /** 觸發牌面板的版位。高度只由觸發文字行數決定。 */
    val triggerPanelBounds: DecisionBounds
        get() {
            val width = maxOf(PREVIEW_TILE_WIDTH, triggerTextWidth) + TRIGGER_PADDING * 2
            val height = TRIGGER_PADDING * 2 + triggerTextHeight + PREVIEW_TILE_HEIGHT
            return DecisionBounds((screenWidth - width) / 2, panelTop - height - PANEL_GAP, width, height)
        }

    /**
     * 觸發文字第 [index] 行的上界。
     *
     * @param index 從零開始的文字行索引。
     * @return 該行上緣座標。
     */
    fun triggerTextLineTop(index: Int): Int = triggerPanelBounds.y + TRIGGER_PADDING + index * TEXT_LINE_HEIGHT

    /** 觸發牌的版位。 */
    val triggerTileBounds: DecisionBounds
        get() = DecisionBounds(
            x = screenWidth / 2 - PREVIEW_TILE_WIDTH / 2,
            y = triggerPanelBounds.y + TRIGGER_PADDING + triggerTextHeight,
            width = PREVIEW_TILE_WIDTH,
            height = PREVIEW_TILE_HEIGHT,
        )

    /** 觸發文字連同其與觸發牌之間的間距所佔高度。 */
    private val triggerTextHeight: Int
        get() = if (triggerLineCount == 0) 0 else triggerLineCount * TEXT_LINE_HEIGHT + TRIGGER_GAP

    internal companion object {
        /**
         * 計算觸發文字換行前可用的最大寬度。
         *
         * @param screenWidth GUI 縮放後的畫面寬度（像素）。
         * @return 扣除邊界留白後的可用寬度，至少為一像素。
         */
        fun triggerTextMaximumWidth(screenWidth: Int): Int = (screenWidth - SCREEN_MARGIN * 2 - TRIGGER_PADDING * 2).coerceAtLeast(1)

        /** 每張操作卡的固定寬度（像素）。 */
        const val CARD_WIDTH = 92

        /** 含說明文字的卡片優先使用的寬度。 */
        const val TEXT_CARD_WIDTH = 156

        /** 維持緊湊卡片寬度的預覽牌張數上限。 */
        const val COMPACT_PREVIEW_TILE_COUNT = 4

        /** 操作卡的最小高度（像素）。 */
        const val MIN_CARD_HEIGHT = 62

        /** 卡片內容與卡片邊緣的留白（像素）。 */
        const val CARD_PADDING = 4

        /** 相鄰操作卡的間距（像素）。 */
        const val CARD_GAP = 5

        /** 操作卡按鈕高度（像素）。 */
        const val BUTTON_HEIGHT = 20

        /** 跳過按鈕寬度（像素）。 */
        const val SKIP_BUTTON_WIDTH = 48

        /** 面板內容與面板邊緣的留白（像素）。 */
        const val PANEL_PADDING = 6

        /** 面板標題列高度（像素）。 */
        const val HEADER_HEIGHT = 24

        /** 標題列左右兩側保留區域的寬度（像素）。 */
        const val HEADER_SIDE_WIDTH = 58

        /** 預覽牌寬度（像素）。 */
        const val PREVIEW_TILE_WIDTH = 18

        /** 預覽牌高度（像素）。 */
        const val PREVIEW_TILE_HEIGHT = 24

        /** 同一張卡片內相鄰預覽牌的間距（像素）。 */
        const val PREVIEW_TILE_GAP = 2

        /** 預覽牌與按鈕標籤之間的間距（像素）。 */
        const val TILE_BUTTON_GAP = 3

        /** 預覽牌與中央說明之間的間距。 */
        const val PREVIEW_TEXT_GAP = 3

        /** 中央說明與按鈕提示之間的間距。 */
        const val TEXT_SECTION_GAP = 2

        /** 文字區與卡片按鈕之間的間距。 */
        const val TEXT_BUTTON_GAP = 3

        /** 觸發牌面板內容與邊緣的留白（像素）。 */
        const val TRIGGER_PADDING = 6

        /** 觸發文字與觸發牌之間的間距（像素）。 */
        const val TRIGGER_GAP = 3

        /** 觸發牌面板與操作面板之間的間距（像素）。 */
        const val PANEL_GAP = 5

        /** 操作面板與畫面邊緣保留的距離（像素）。 */
        const val SCREEN_MARGIN = 8

        /** 多行觸發文字的行高（像素）。 */
        const val TEXT_LINE_HEIGHT = 10

        /** 卡片列與水平捲軸之間的間距（像素）。 */
        const val SCROLLBAR_GAP = 4

        /** 水平捲軸高度（像素）。 */
        const val SCROLLBAR_HEIGHT = 4

        /** 水平捲軸滑塊的最小寬度（像素）。 */
        const val MIN_SCROLLBAR_THUMB_WIDTH = 18

        /** 卡片說明換行前的最大寬度。 */
        const val TOOLTIP_MAX_WIDTH = 200

        /** 原版 tooltip 外框超出內容區的距離。 */
        const val TOOLTIP_FRAME = 4

        /** 卡片說明 tooltip 外框與面板之間的間距。 */
        const val TOOLTIP_GAP = 2

        /** 滾輪一格捲動的距離。 */
        const val SCROLL_STEP = 48.0
    }
}
