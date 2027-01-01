package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.MarqueeState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.drawWrappedDescription
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.wrapDescription
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.releaseMouseButton
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil

/**
 * 可以放進任何畫面的操作面板，列出玩家目前可以選擇的動作。
 *
 * - 內容由 [decisionPanelContent] 組出、版面幾何由 [DecisionCardLayout] 計算、面板由 [drawDecisionPanel] 畫出。
 * - 這個類別負責建立按鈕、分派滑鼠輸入、畫出按鈕、倒數與卡片說明，並把點擊意圖接回 [PlayerDecisionHudController]。
 * - 所在的畫面把尺寸、繪製與滑鼠事件交過來。面板不處理的滑鼠事件回傳 false，由畫面自行處理。
 *
 * @property prompt 面板呈現的權威決策提示。
 * @param isReaction 是否為回應他家動作的決策，決定跳過時提交 Pass 或進入直接出牌。
 * @property controller 接收玩家操作並提供文字、倒數與牌面繪製功能的控制器。
 * @property ratioY 面板的垂直位置比例。
 */
internal class DecisionPanel(
    private val prompt: PlayerDecisionPromptDto,
    isReaction: Boolean,
    private val controller: PlayerDecisionHudController,
    private val ratioY: () -> Double,
) {
    /** 玩家可以做的選擇。 */
    private val choices = DecisionChoices(prompt, isReaction, controller)

    /** 面板所呈現的決策識別碼，供所在的畫面判斷是否過期。 */
    val decisionKey: String
        get() = prompt.decisionKey

    /** 繪製與量測文字的字型。 */
    private val font: Font
        get() = Minecraft.getInstance().font

    /** 所在畫面的寬度。 */
    private var width = 0

    /** 所在畫面的高度。 */
    private var height = 0

    /** 目前呈現的全部選項卡。 */
    private var visibleEntries: List<DecisionEntry> = emptyList()

    /** 跟隨橫向捲動內容移動的選項按鈕。 */
    private var cardButtons: List<Button> = emptyList()

    /** 固定在 header 右側的跳過按鈕。 */
    private var skipButton: Button? = null

    /** 目前操作卡片的水平捲動量。 */
    private var horizontalScroll = 0.0

    /** 是否已完成畫面開啟時的預設捲動位置。resize 造成的重建不應覆蓋玩家已手動調整的位置。 */
    private var horizontalScrollInitialized = false

    /** 是否正在拖曳 scrollbar thumb。 */
    private var draggingScrollbar = false

    /** 本次決策出現過的最大倒數寬度。只增不減，讓標題列與面板寬度不隨秒數位數變化。 */
    private var reservedTimerWidth = 0

    /** 開始拖曳時的游標水平座標。 */
    private var scrollbarDragStartX = 0.0

    /** 開始拖曳時的內容水平捲動量。 */
    private var scrollbarDragStartScroll = 0.0

    /** 卡片說明放不下時，末行的跑馬燈進度。 */
    private val descriptionMarquee = MarqueeState()

    /**
     * 依所在畫面的尺寸建立固定單列、可水平捲動的選項卡。畫面開啟與改變大小時呼叫。
     *
     * @param width 畫面寬度。
     * @param height 畫面高度。
     */
    fun resize(width: Int, height: Int) {
        this.width = width
        this.height = height
        visibleEntries = panelContent().entries
        reservedTimerWidth = maxOf(reservedTimerWidth, controller.timerOverlayWidth(HEADER_TIMER_SCALE) ?: 0)
        val layout = layout()
        horizontalScroll = if (horizontalScrollInitialized) {
            horizontalScroll.coerceIn(0.0, layout.maximumScroll)
        } else {
            horizontalScrollInitialized = true
            layout.maximumScroll
        }
        val placements = layout.cardPlacements(horizontalScroll)
        cardButtons = visibleEntries.mapIndexed { index, entry ->
            val bounds = layout.cardButtonBounds(placements[index])
            RestartableMarqueeButtonWidget.builder(entry.label) { choices.choose(entry) }
                .dimensions(bounds.x, bounds.y, bounds.width, bounds.height)
                .build()
        }
        skipButton = if (choices.canSkip) {
            val bounds = layout.skipButtonBounds
            RestartableMarqueeButtonWidget.builder(controller.decisionTexts.skipLabel(prompt.ruleModuleId)) { choices.skip() }
                .dimensions(bounds.x, bounds.y, bounds.width, bounds.height)
                .build()
        } else {
            null
        }
        refreshSubmissionState()
    }

    /** 等待伺服器確認最終提交期間停用所有按鈕，遭拒後恢復。 */
    private fun refreshSubmissionState() {
        val active = !controller.isSubmissionPending(prompt.decisionKey)
        cardButtons.forEach { it.active = active }
        skipButton?.active = active
    }

    /**
     * 游標是否在面板或面板上方的觸發牌上。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @return 在面板範圍內時為 true。
     */
    fun contains(mouseX: Double, mouseY: Double): Boolean {
        val content = panelContent()
        val layout = measurePanel(content).geometry
        if (mouseX >= layout.panelLeft && mouseX < layout.panelRight && mouseY >= layout.panelTop && mouseY < layout.panelBottom) return true
        if (content.triggerTileAssetKey == null) return false
        val trigger = layout.triggerPanelBounds
        return mouseX >= trigger.x && mouseX < trigger.x + trigger.width && mouseY >= trigger.y && mouseY < trigger.y + trigger.height
    }

    /**
     * 操作區內的滾輪一律轉為水平捲動。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param amount 捲動量，往上為正。
     * @return 已處理時為 true。
     */
    fun mouseScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        val layout = layout()
        if (
            layout.hasOverflow &&
            mouseX in layout.viewportLeft.toDouble()..layout.viewportRight.toDouble() &&
            mouseY in layout.panelTop.toDouble()..layout.panelBottom.toDouble()
        ) {
            horizontalScroll = layout.scrollFromWheel(horizontalScroll, amount)
            return true
        }
        return false
    }

    /**
     * 按下滑鼠。捲軸可以直接點擊或開始拖曳，卡片按鈕只在看得到的範圍內接收輸入。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param button 滑鼠按鈕。
     * @return 已處理時為 true。
     */
    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        refreshSubmissionState()
        val layout = layout()
        if (
            layout.hasOverflow &&
            button == 0 &&
            mouseX in layout.viewportLeft.toDouble()..layout.viewportRight.toDouble() &&
            mouseY in layout.scrollbarTop.toDouble()..(layout.scrollbarTop + DecisionCardLayout.SCROLLBAR_HEIGHT).toDouble()
        ) {
            val thumb = layout.scrollbarThumb(horizontalScroll)
            if (mouseX !in thumb.left.toDouble()..thumb.right.toDouble()) {
                horizontalScroll = layout.scrollFromThumbLeft(mouseX - thumb.width / 2.0, horizontalScroll)
            }
            draggingScrollbar = true
            scrollbarDragStartX = mouseX
            scrollbarDragStartScroll = horizontalScroll
            return true
        }
        if (skipButton?.mouseClicked(mouseX, mouseY, button) == true) return true
        if (
            mouseX in layout.viewportLeft.toDouble()..layout.viewportRight.toDouble() &&
            mouseY in layout.cardTop.toDouble()..layout.cardBottom.toDouble()
        ) {
            return cardButtons.any { it.pressMouseButton(mouseX, mouseY, button) }
        }
        return false
    }

    /**
     * 拖曳捲軸時依可移動的比例捲動內容。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param button 滑鼠按鈕。
     * @return 已處理時為 true。
     */
    fun mouseDragged(mouseX: Double, button: Int): Boolean {
        if (draggingScrollbar && button == 0) {
            horizontalScroll = layout().scrollFromDrag(scrollbarDragStartScroll, mouseX - scrollbarDragStartX)
            return true
        }
        return false
    }

    /** 結束選項列的捲軸拖曳。 */
    fun endPointerDrags() {
        draggingScrollbar = false
    }

    /**
     * 放開滑鼠，結束捲軸拖曳。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param button 滑鼠按鈕。
     * @return 已處理時為 true。
     */
    fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == 0 && draggingScrollbar) {
            draggingScrollbar = false
            return true
        }
        skipButton?.mouseReleased(mouseX, mouseY, button)
        cardButtons.forEach { it.releaseMouseButton(mouseX, mouseY, button) }
        return false
    }

    /**
     * 繪製操作面板、按鈕、倒數與卡片說明。
     *
     * @param context 本幀繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     */
    fun render(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        refreshSubmissionState()
        reservedTimerWidth = maxOf(reservedTimerWidth, controller.timerOverlayWidth(HEADER_TIMER_SCALE) ?: 0)
        val content = panelContent()
        val measured = measurePanel(content)
        val layout = measured.geometry
        val placements = layout.cardPlacements(horizontalScroll)
        updateCardButtonPositions(layout, placements)
        context.drawDecisionPanel(
            renderer = font,
            measured = measured,
            content = content,
            placements = placements,
            scroll = horizontalScroll,
            mouseX = mouseX,
            mouseY = mouseY,
            drawTile = { assetKey, x, y -> drawTile(context, assetKey, x, y) },
        ) {
            cardButtons.forEach { it.render(context, mouseX, mouseY, delta) }
        }
        skipButton?.render(context, mouseX, mouseY, delta)
        controller.timerOverlayWidth(HEADER_TIMER_SCALE)?.let { timerWidth ->
            controller.renderTimerOverlay(
                context = context,
                y = layout.headerTextTop(font.lineHeight),
                centerX = layout.timerLeft + timerWidth / 2,
                scale = HEADER_TIMER_SCALE,
            )
        }
        renderDescriptionTooltip(context, layout, placements, mouseX, mouseY)
    }

    /**
     * 游標停在有說明的卡片上時，在面板外緣對齊該卡片顯示說明，不覆蓋卡片列。
     *
     * @param context 本幀繪製環境。
     * @param layout 操作面板的版面資訊。
     * @param placements 與選項順序一致的卡片範圍。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     */
    private fun renderDescriptionTooltip(
        context: GuiGraphics,
        layout: DecisionCardLayout,
        placements: List<DecisionBounds>,
        mouseX: Int,
        mouseY: Int,
    ) {
        val index = placements.indexOfFirst { placement ->
            mouseX in layout.viewportLeft until layout.viewportRight &&
                mouseX in placement.x until placement.x + placement.width &&
                mouseY in placement.y until placement.y + placement.height
        }
        val description = visibleEntries.getOrNull(index)?.description
        val maximumWidth = layout.descriptionTooltipWidth
        val maximumLines = layout.descriptionTooltipHeight / font.lineHeight
        if (description == null || maximumWidth == 0 || maximumLines == 0) {
            descriptionMarquee.offset(subject = null, overflow = 0)
            return
        }
        val lines = font.wrapDescription(description, maximumWidth)
        val lineCount = minOf(lines.size, maximumLines)
        if (lineCount == 0) {
            descriptionMarquee.offset(subject = null, overflow = 0)
            return
        }
        val width = if (lines.size > lineCount) maximumWidth else lines.maxOf(font::width).coerceIn(1, maximumWidth)
        val height = lineCount * font.lineHeight
        val position = layout.descriptionTooltipPosition(card = placements[index], width = width, height = height)
        TooltipRenderUtil.renderTooltipBackground(context, position.x, position.y, width, height, DESCRIPTION_TOOLTIP_Z)
        context.pose().pushPose()
        context.pose().translate(0f, 0f, DESCRIPTION_TOOLTIP_Z.toFloat())
        drawWrappedDescription(
            context = context,
            renderer = font,
            lines = lines,
            visibleLines = lineCount,
            left = position.x,
            top = position.y,
            width = width,
            color = DESCRIPTION_TEXT_COLOR,
            marquee = descriptionMarquee,
            subject = index,
        )
        context.pose().popPose()
    }

    /** 目前畫面寬度下的面板內容。觸發文字依畫面寬度換行。 */
    private fun panelContent(): DecisionPanelContent = decisionPanelContent(
        prompt = prompt,
        texts = controller.decisionTexts,
        resolvePlayerName = controller::resolveTriggerPlayerName,
        renderer = font,
        screenWidth = width,
    )

    /**
     * 依目前畫面尺寸、垂直位置與實際文字量測結果計算版面位置。
     *
     * @return 操作面板與各控制項的版面資訊。
     */
    private fun layout(): DecisionCardLayout = measurePanel(panelContent()).geometry

    /**
     * 一次量測操作面板的幾何與卡片文字。
     *
     * @param content 此次繪製的面板內容。
     * @return 幾何與已換行的卡片文字。
     */
    private fun measurePanel(content: DecisionPanelContent): MeasuredDecisionPanel = decisionPanelLayout(
        content = content,
        renderer = font,
        screenWidth = width,
        screenHeight = height,
        panelRatioY = ratioY(),
        timerWidth = reservedTimerWidth,
    )

    /**
     * 使用完整牌面 UV 等比例縮放預覽牌。卡片預覽一律直立，不套用鳴牌後最終桌面朝向。
     *
     * @param context 本幀繪製環境。
     * @param assetKey 牌面素材識別碼。
     * @param x 牌面左界。
     * @param y 牌面上界。
     */
    private fun drawTile(context: GuiGraphics, assetKey: String, x: Int, y: Int) {
        controller.renderTileFace(
            context = context,
            assetKey = assetKey,
            x = x,
            y = y,
            tileWidth = DecisionCardLayout.PREVIEW_TILE_WIDTH,
            tileHeight = DecisionCardLayout.PREVIEW_TILE_HEIGHT,
        )
    }

    /**
     * 每幀同步因拖曳或滾輪移動後的按鈕座標。
     *
     * @param layout 操作面板的版面資訊。
     * @param placements 與按鈕順序一致的卡片範圍。
     */
    private fun updateCardButtonPositions(layout: DecisionCardLayout, placements: List<DecisionBounds>) {
        cardButtons.forEachIndexed { index, button ->
            val bounds = layout.cardButtonBounds(placements[index])
            button.x = bounds.x
            button.y = bounds.y
        }
    }

    private companion object {
        /** 卡片說明提示框的繪製深度，與原生提示框相同，蓋在畫面其他內容上方。 */
        const val DESCRIPTION_TOOLTIP_Z: Int = 400

        /** 卡片說明文字顏色，與原生提示框文字相同。 */
        const val DESCRIPTION_TEXT_COLOR: Int = 0xFFFFFF
    }
}
