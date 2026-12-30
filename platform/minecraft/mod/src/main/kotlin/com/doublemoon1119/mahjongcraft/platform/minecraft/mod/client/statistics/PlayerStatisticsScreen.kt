package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ControlTooltip
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CycleButtonInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOverlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.PixelScrollState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseFailure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryPageFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout.Bounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.translationKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsItemDisplayRegistry
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import kotlin.uuid.Uuid

/**
 * 對局數據畫面：一位玩家的名次、和牌率、放銃率與規則登記的統計項目。可依規則、對局範圍與對手篩選。
 *
 * @property controller 條件與查詢。
 * @property playerId 顯示的玩家。
 * @property playerName 顯示的玩家名稱。
 * @property ruleName 規則模組 ID 的顯示名稱。
 * @property portraits 玩家頭像的繪製。
 * @property itemDisplays 規則登記的統計項目的名稱與格式。
 * @property returnScreen 返回時回到的畫面。關回遊戲時為 null。
 */
internal class PlayerStatisticsScreen(
    val controller: PlayerStatisticsController,
    private val playerId: Uuid,
    private val playerName: String,
    private val ruleName: (String) -> Component,
    private val portraits: PlayerPortraitRenderer,
    private val itemDisplays: PlayerStatisticsItemDisplayRegistry,
    private val returnScreen: Screen?,
) : MahjongScreen(Component.translatable(MinecraftStatisticsScreenKeys.TITLE)) {
    /** 卡片的繪製。 */
    private val cards by lazy { PlayerStatisticsCards(font = font, portraits = portraits, itemDisplays = itemDisplays) }

    /** 規則選擇器的展開清單。 */
    private val dropdown = DropdownOverlay()

    /** 卡片的捲動與捲軸拖曳狀態。 */
    private val scrolling = PixelScrollState()

    /** 規則選擇器。 */
    private lateinit var ruleButton: RestartableMarqueeButtonWidget

    /** 對局範圍按鈕。 */
    private lateinit var periodButton: RestartableMarqueeButtonWidget

    /** 對手篩選按鈕。 */
    private lateinit var humansButton: RestartableMarqueeButtonWidget

    /** 重新整理按鈕。 */
    private lateinit var refreshButton: RestartableMarqueeButtonWidget

    /** 目前選擇的條件。 */
    private val conditions: PlayerStatisticsConditions get() = controller.state.conditions

    /** 可以顯示的對局數據。還沒取得或沒有符合的對局時為 null。 */
    private val shown: PlayerStatisticsDto?
        get() = controller.state.response?.statistics?.takeIf { it.matchCountByRank.isNotEmpty() }

    /** 目前內容的版面。 */
    private val layout: PlayerStatisticsLayout
        get() {
            val statistics = shown
            return PlayerStatisticsLayout(
                windowWidth = width,
                windowHeight = height,
                ruleLabelWidth = font.width(RULE_LABEL),
                periodLabelWidth = font.width(PERIOD_LABEL),
                humansLabelWidth = font.width(HUMANS_LABEL),
                hasStatus = statusText() != null,
                rankCount = statistics?.playerCount ?: 0,
                detailCount = statistics?.let { cards.details(it).size } ?: 0,
            )
        }

    override fun init() {
        dropdown.close()
        scrolling.release()
        clearWidgets()
        val layout = layout
        ruleButton = button(ruleText(), layout.rule) { toggleRuleList() }
        ruleButton.selectorExpanded = { dropdown.isOpenFor(RULE_SELECTOR_KEY) }
        periodButton = button(periodName(conditions.recentOnly), layout.period, cycles = true) {
            controller.select(conditions.copy(recentOnly = !conditions.recentOnly))
        }
        humansButton = button(humansName(conditions.humans), layout.humans, cycles = true) {
            controller.select(conditions.copy(humans = CycleButtonInput.next(options = StatisticsHumanFilterDto.entries, current = conditions.humans)))
        }
        refreshButton = button(Component.translatable(MinecraftHistoryScreenKeys.REFRESH), layout.refresh) { controller.refresh() }
        val leaveKey = if (returnScreen == null) MinecraftHistoryScreenKeys.CLOSE else MinecraftHistoryScreenKeys.BACK
        button(Component.translatable(leaveKey), layout.frame.footerSlot(HistoryPageFrame.LAST_SLOT)) { onClose() }
    }

    /**
     * 加入沿用跑馬燈行為的按鈕。
     *
     * @param label 按鈕文字。
     * @param bounds 按鈕範圍。
     * @param cycles 是否為依序切換選項、可用右鍵往回切換的按鈕。
     * @param action 按下後的行為。
     * @return 已加入畫面的按鈕。
     */
    private fun button(label: Component, bounds: Bounds, cycles: Boolean = false, action: () -> Unit): RestartableMarqueeButtonWidget {
        val builder = RestartableMarqueeButtonWidget.builder(label) { action() }.dimensions(bounds.x, bounds.y, bounds.width, bounds.height)
        if (cycles) builder.pressesOnSecondaryClick()
        return addRenderableWidget(builder.build())
    }

    /** 打完過對局的規則。 */
    private fun playedRules(): List<String> = controller.state.response?.playedRuleModuleIds.orEmpty()

    /** 規則選擇器的文字。 */
    private fun ruleText(): Component = conditions.ruleModuleId?.let(ruleName) ?: Component.literal(PlayerStatisticsText.NONE)

    /** 對局範圍的名稱。 */
    private fun periodName(recentOnly: Boolean): Component = if (recentOnly) {
        Component.translatable(MinecraftStatisticsScreenKeys.PERIOD_RECENT, PlayerStatisticsConditions.RECENT_MATCH_LIMIT)
    } else {
        Component.translatable(MinecraftStatisticsScreenKeys.PERIOD_ALL)
    }

    /** 對手篩選的名稱。 */
    private fun humansName(filter: StatisticsHumanFilterDto): Component = Component.translatable(PlayerStatisticsText.humansKey(filter))

    /** 展開或收合規則清單。 */
    private fun toggleRuleList() {
        val rules = playedRules()
        if (rules.isEmpty()) return
        dropdown.toggle(
            key = RULE_SELECTOR_KEY,
            anchor = ruleButton,
            options = rules.map { DropdownOption(label = ruleName(it)) },
            selectedIndex = rules.indexOf(conditions.ruleModuleId).takeIf { it >= 0 },
        ) { index -> controller.select(conditions.copy(ruleModuleId = rules[index])) }
    }

    /**
     * 依目前的條件與內容更新按鈕的位置、文字、提示與是否可以操作。
     *
     * @param layout 目前版面。
     */
    private fun updateButtons(layout: PlayerStatisticsLayout) {
        val rules = playedRules()
        ruleButton.setPosition(layout.rule.x, layout.rule.y)
        ruleButton.message = ruleText()
        ruleButton.active = rules.isNotEmpty()
        ruleButton.tooltip = Tooltip.create(
            ControlTooltip.options(
                description = Component.translatable(MinecraftStatisticsScreenKeys.RULE_TOOLTIP),
                labels = rules.map(ruleName),
                currentIndex = rules.indexOf(conditions.ruleModuleId),
            ),
        )
        periodButton.message = periodName(conditions.recentOnly)
        periodButton.tooltip = Tooltip.create(
            ControlTooltip.options(
                description = Component.translatable(MinecraftStatisticsScreenKeys.PERIOD_TOOLTIP),
                labels = PERIODS.map(::periodName),
                currentIndex = PERIODS.indexOf(conditions.recentOnly),
                hints = CycleButtonInput.hintTexts(optionCount = PERIODS.size),
            ),
        )
        humansButton.message = humansName(conditions.humans)
        humansButton.tooltip = Tooltip.create(
            ControlTooltip.options(
                description = Component.translatable(MinecraftStatisticsScreenKeys.HUMANS_TOOLTIP),
                labels = StatisticsHumanFilterDto.entries.map(::humansName),
                currentIndex = conditions.humans.ordinal,
                hints = CycleButtonInput.hintTexts(optionCount = StatisticsHumanFilterDto.entries.size),
            ),
        )
        refreshButton.active = controller.state.status != HistoryBrowseStatus.Loading
    }

    override fun render(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        val pointerX = dropdown.pointer(mouseX)
        val pointerY = dropdown.pointer(mouseY)
        val layout = layout
        updateButtons(layout)
        renderScreenBackground(context, mouseX, mouseY, delta)
        renderContentBackground(context)
        ScreenRendering.title(context, font, title, width)
        context.drawString(font, RULE_LABEL, layout.ruleLabelX, layout.rule.y + layout.labelInset, ScreenRendering.TEXT_COLOR)
        context.drawString(font, PERIOD_LABEL, layout.periodLabelX, layout.period.y + layout.labelInset, ScreenRendering.TEXT_COLOR)
        context.drawString(font, HUMANS_LABEL, layout.humansLabelX, layout.humans.y + layout.labelInset, ScreenRendering.TEXT_COLOR)
        statusText()?.let {
            val color = if (controller.state.status is HistoryBrowseStatus.Failed) ScreenRendering.ERROR_TEXT_COLOR else ScreenRendering.WARNING_TEXT_COLOR
            context.drawCenteredString(font, fitClientText(font, it, layout.frame.contentWidth), width / 2, layout.statusY, color)
        }
        renderCards(context, layout)
        renderWidgets(context, pointerX, pointerY, delta)
        val statistics = shown
        if (statistics != null && !scrolling.isDragging && pointerY in layout.contentTop until layout.contentBottom) {
            val lines = cards.tooltip(layout, statistics, pointerX = pointerX, pointerY = pointerY - contentOffset(layout))
            lines?.let { context.renderComponentTooltip(font, it, mouseX, mouseY) }
        }
        dropdown.render(context, font, height, mouseX, mouseY)
    }

    /** 內容上界扣掉捲動偏移的 Y 座標。 */
    private fun contentOffset(layout: PlayerStatisticsLayout): Int = layout.contentTop - scrolling.offset.toInt()

    /** 內容的總高度。沒有對局數據時只有玩家卡片與說明。 */
    private fun cardsHeight(layout: PlayerStatisticsLayout): Int = if (shown == null) layout.headline.bottom else layout.cardsHeight

    /** 繪製可捲動的卡片與捲軸。 */
    private fun renderCards(context: GuiGraphics, layout: PlayerStatisticsLayout) {
        val contentHeight = cardsHeight(layout)
        scrolling.clamp(layout = layout, contentHeight = contentHeight)
        val offset = contentOffset(layout)
        val statistics = shown
        context.enableScissor(layout.frame.contentLeft, layout.contentTop, layout.frame.contentRight, layout.contentBottom)
        cards.renderPlayer(context, layout.player, offset, playerId, Component.literal(playerName), controller.state.response?.statistics?.let(::totalsText))
        if (statistics == null) {
            context.drawCenteredString(font, emptyText(), width / 2, offset + layout.headline.y + EMPTY_OFFSET, ScreenRendering.TEXT_COLOR)
        } else {
            cards.renderStatistics(context, layout, offset, statistics)
        }
        context.disableScissor()
        VerticalScrollbar.render(context, layout.frame.scrollbarLeft, layout.scrollbar(contentHeight = contentHeight, scroll = scrolling.offset))
    }

    /** 對局數與局數的文字。 */
    private fun totalsText(statistics: PlayerStatisticsDto): Component = Component.translatable(
        MinecraftStatisticsScreenKeys.TOTALS,
        statistics.matchCountByRank.values.sum(),
        statistics.roundCount,
    )

    /** 工具列下方的狀態文字：查詢失敗的原因，或正在由牌譜補算。沒有時為 null。 */
    private fun statusText(): Component? {
        val state = controller.state
        val status = state.status
        return when {
            status is HistoryBrowseStatus.Failed -> Component.translatable(
                if (status.reason == HistoryBrowseFailure.NOT_AVAILABLE) MinecraftStatisticsScreenKeys.UNAVAILABLE else status.reason.translationKey,
            )
            state.response?.importInProgress == true -> Component.translatable(MinecraftStatisticsScreenKeys.IMPORTING)
            else -> null
        }
    }

    /** 沒有對局數據可以顯示時的說明。查詢失敗時原因已經顯示在狀態文字，為空白。 */
    private fun emptyText(): Component = when (controller.state.status) {
        is HistoryBrowseStatus.Failed -> Component.empty()
        HistoryBrowseStatus.Ready -> Component.translatable(
            if (controller.state.response?.ruleModuleId == null) MinecraftStatisticsScreenKeys.EMPTY else MinecraftStatisticsScreenKeys.EMPTY_FILTERED,
        )
        HistoryBrowseStatus.Idle, HistoryBrowseStatus.Loading -> Component.translatable(MinecraftHistoryScreenKeys.LOADING)
    }

    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        if (dropdown.mouseScrolled(font, height, amount)) return true
        val layout = layout
        if (mouseY < layout.contentTop || mouseY >= layout.contentBottom) return super.mouseWheelScrolled(mouseX, mouseY, amount)
        scrolling.scrollBy(amount = amount, layout = layout, contentHeight = cardsHeight(layout))
        return true
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (dropdown.mouseClicked(font, height, mouseX, mouseY, button)) return true
        val layout = layout
        val overScrollbar = layout.frame.isOverScrollbar(mouseX = mouseX, mouseY = mouseY, top = layout.contentTop, bottom = layout.contentBottom)
        if (button == 0 && overScrollbar && scrolling.press(mouseY = mouseY, layout = layout, contentHeight = cardsHeight(layout))) return true
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        if (dropdown.isOpen) return true
        val layout = layout
        if (button == 0 && scrolling.drag(mouseY = mouseY, layout = layout, contentHeight = cardsHeight(layout))) return true
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val handled = button == 0 && scrolling.release()
        return handled || super.mouseReleased(mouseX, mouseY, button)
    }

    /** 結束捲軸拖曳。 */
    override fun endPointerDrags() {
        scrolling.release()
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean = dropdown.keyPressed(font, height, keyCode) || super.keyPressed(keyCode, scanCode, modifiers)

    /** 下拉清單展開時，暫停底層控制項的提示框。 */
    override fun setTooltipForNextRenderPass(lines: List<FormattedCharSequence>, positioner: ClientTooltipPositioner, focused: Boolean) {
        if (!dropdown.isOpen) super.setTooltipForNextRenderPass(lines, positioner, focused)
    }

    override fun isPauseScreen(): Boolean = false

    override fun onClose() {
        minecraft?.setScreen(returnScreen)
    }

    /** 畫面使用的標籤與尺寸。 */
    private companion object {
        /** 規則選擇器的識別值。 */
        const val RULE_SELECTOR_KEY = "rule"

        /** 對局範圍的選項，依切換順序排列。 */
        val PERIODS = listOf(false, true)

        /** 說明文字與玩家卡片下方的距離。 */
        const val EMPTY_OFFSET = 12

        /** 「規則」標籤。 */
        val RULE_LABEL: Component = Component.translatable(MinecraftStatisticsScreenKeys.RULE)

        /** 「範圍」標籤。 */
        val PERIOD_LABEL: Component = Component.translatable(MinecraftStatisticsScreenKeys.PERIOD)

        /** 「對手」標籤。 */
        val HUMANS_LABEL: Component = Component.translatable(MinecraftStatisticsScreenKeys.HUMANS)
    }
}
