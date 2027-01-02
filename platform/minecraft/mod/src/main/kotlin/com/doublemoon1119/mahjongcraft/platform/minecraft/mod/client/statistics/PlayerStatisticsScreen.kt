package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsAccessDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingActionDto
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.render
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
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryPageFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout.Bounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsItemDisplayRegistry
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.uuid.Uuid

/**
 * 對局數據畫面：一位玩家的名次、和牌率、放銃率與規則登記的統計項目。可依規則、對局範圍與對手篩選。
 *
 * - 查看自己時可以改變公開範圍、分享與查看其他玩家。這個世界沒有開放給其他玩家時不顯示這些按鈕。
 * - 玩家卡片下方是由進度取得的徽章。查看自己時可以點擊釘選，查看其他玩家時依對方釘選的順序顯示。
 * - 查看其他玩家途中不能再查看時，已經顯示的內容保留，但不能改變條件或重新整理。
 *
 * @property controller 條件與查詢。
 * @property playerId 顯示的玩家。
 * @property playerName 顯示的玩家名稱。還不知道時為 null，等伺服器回覆。
 * @property openedFromShare 是否由聊天室的分享開啟。
 * @property ruleName 規則模組 ID 的顯示名稱。
 * @property portraits 玩家頭像的繪製。
 * @property itemDisplays 規則登記的統計項目的名稱與格式。
 * @property winCards 以文字繪製器建立和牌卡片的繪製。
 * @property now 計算分享倒數的目前時間。
 * @property browsePlayers 開啟玩家清單。
 * @property returnScreen 返回時回到的畫面。關回遊戲時為 null。
 */
internal class PlayerStatisticsScreen(
    val controller: PlayerStatisticsController,
    private val playerId: Uuid,
    private val playerName: String?,
    private val openedFromShare: Boolean,
    private val ruleName: (String) -> Component,
    private val portraits: PlayerPortraitRenderer,
    private val itemDisplays: PlayerStatisticsItemDisplayRegistry,
    private val winCards: (Font) -> StatisticsWinCards,
    private val now: () -> Duration,
    private val browsePlayers: (Screen) -> Unit,
    private val returnScreen: Screen?,
) : MahjongScreen(Component.translatable(MinecraftStatisticsScreenKeys.TITLE)) {
    /** 卡片的繪製。 */
    private val cards by lazy { PlayerStatisticsCards(font = font, portraits = portraits, itemDisplays = itemDisplays) }

    /** 近期最大和牌與和牌條目達成次數的繪製。 */
    private val wins by lazy { winCards(font) }

    /** 徽章的繪製。 */
    private val badges by lazy { StatisticsBadges(font = font, registries = checkNotNull(gameClient?.level).registryAccess()) }

    /** 是否展開全部徽章。 */
    private var badgesExpanded = false

    /** 是否展開和牌條目達成次數。 */
    private var patternsExpanded = false

    /** 上一個畫面中和牌的內容與產生它的條件，內容不變時沿用。 */
    private var cachedWins: Pair<WinsKey, StatisticsWinCards.Content>? = null

    /** 規則選擇器的展開清單。 */
    private val dropdown = DropdownOverlay()

    /** 展開規則清單時選擇的規則。查詢失敗而回到原本的規則時收合清單，才能重新選擇。 */
    private var listedRule: String? = null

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

    /** 公開範圍按鈕，隨卡片捲動。 */
    private lateinit var visibilityButton: RestartableMarqueeButtonWidget

    /** 查看其他玩家按鈕，隨卡片捲動。 */
    private lateinit var browseButton: RestartableMarqueeButtonWidget

    /** 分享按鈕。 */
    private lateinit var shareButton: RestartableMarqueeButtonWidget

    /** 停止分享按鈕。 */
    private lateinit var stopSharingButton: RestartableMarqueeButtonWidget

    /** 目前選擇的條件。 */
    private val conditions: PlayerStatisticsConditions get() = controller.state.conditions

    /** 可以顯示的對局數據。還沒取得或沒有符合的對局時為 null。 */
    private val shown: PlayerStatisticsDto?
        get() = controller.state.response?.statistics?.takeIf { it.matchCountByRank.isNotEmpty() }

    /** 目前內容的版面。 */
    private val layout: PlayerStatisticsLayout
        get() {
            val statistics = shown
            val wins = winContent()
            return PlayerStatisticsLayout(
                windowWidth = width,
                windowHeight = height,
                ruleLabelWidth = font.width(RULE_LABEL),
                periodLabelWidth = font.width(PERIOD_LABEL),
                humansLabelWidth = font.width(HUMANS_LABEL),
                visibilityLabelWidth = controller.state.sharing?.let { font.width(VISIBILITY_LABEL) },
                hasStatus = statusText() != null,
                rankCount = statistics?.playerCount ?: 0,
                detailCount = statistics?.let { cards.details(it).size } ?: 0,
                winTilesHeight = wins?.tilesHeight ?: 0,
                winLineCount = wins?.lines?.size ?: 0,
                patternCount = wins?.shownPatternCount,
                badgeCount = controller.state.badges.size,
                badgesExpanded = badgesExpanded,
            )
        }

    /** 目前顯示的對局數據中和牌的內容。沒有對局數據時為 null。 */
    private fun winContent(): StatisticsWinCards.Content? {
        val statistics = shown ?: return null
        val ruleModuleId = controller.state.response?.ruleModuleId ?: return null
        val key = WinsKey(statistics, HistoryPageFrame(windowWidth = width, windowHeight = height).contentWidth, patternsExpanded)
        cachedWins?.let { (cachedKey, content) -> if (cachedKey.isSameAs(key)) return content }
        return wins.content(ruleModuleId, statistics, cardWidth = key.contentWidth, patternsExpanded = patternsExpanded).also { cachedWins = key to it }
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
        visibilityButton = contentButton(visibilityName(isPublic = false), layout.visibility, cycles = true) {
            val isPublic = controller.state.sharing?.isPublic == true
            controller.changeSharing(if (isPublic) StatisticsSharingActionDto.MAKE_PRIVATE else StatisticsSharingActionDto.MAKE_PUBLIC)
        }
        browseButton = contentButton(Component.translatable(MinecraftStatisticsScreenKeys.BROWSE), layout.browse) { browsePlayers(this) }
        shareButton = button(Component.translatable(MinecraftStatisticsScreenKeys.SHARE), layout.frame.footerSlot(SHARE_SLOT)) {
            controller.changeSharing(StatisticsSharingActionDto.SHARE)
        }
        stopSharingButton = button(Component.translatable(MinecraftStatisticsScreenKeys.STOP_SHARING), layout.frame.footerSlot(STOP_SHARING_SLOT)) {
            controller.changeSharing(StatisticsSharingActionDto.STOP_SHARING)
        }
        stopSharingButton.setTooltip(Tooltip.create(Component.translatable(MinecraftStatisticsScreenKeys.STOP_SHARING_TOOLTIP)))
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

    /**
     * 加入隨卡片捲動的按鈕。只在內容區內可以點，由 [renderCards] 在裁切範圍內繪製。
     *
     * @param label 按鈕文字。
     * @param bounds 按鈕範圍，以內容上界為 0。
     * @param cycles 是否為可用右鍵往回切換的按鈕。
     * @param action 按下後的行為。
     * @return 已加入畫面的按鈕。
     */
    private fun contentButton(label: Component, bounds: Bounds, cycles: Boolean = false, action: () -> Unit): RestartableMarqueeButtonWidget {
        val builder = RestartableMarqueeButtonWidget.builder(label) { action() }.dimensions(bounds.x, bounds.y, bounds.width, bounds.height)
        if (cycles) builder.pressesOnSecondaryClick()
        val button = builder.build()
        button.clickClip = { _, mouseY -> layout.let { mouseY >= it.contentTop && mouseY < it.contentBottom } }
        return addWidget(button)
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

    /** 公開範圍的名稱。 */
    private fun visibilityName(isPublic: Boolean): Component = Component.translatable(if (isPublic) MinecraftStatisticsScreenKeys.VISIBILITY_PUBLIC else MinecraftStatisticsScreenKeys.VISIBILITY_ONLY_SELF)

    /** 展開或收合規則清單。 */
    private fun toggleRuleList() {
        val rules = playedRules()
        if (rules.isEmpty()) return
        listedRule = conditions.ruleModuleId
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
        if (dropdown.isOpen && listedRule != conditions.ruleModuleId) dropdown.close()
        ruleButton.message = ruleText()
        val canQuery = !controller.state.accessLost
        ruleButton.active = canQuery && rules.isNotEmpty()
        periodButton.active = canQuery
        humansButton.active = canQuery
        ruleButton.setTooltip(
            tooltip = Tooltip.create(
                ControlTooltip.options(
                    description = Component.translatable(MinecraftStatisticsScreenKeys.RULE_TOOLTIP),
                    labels = rules.map(ruleName),
                    currentIndex = rules.indexOf(conditions.ruleModuleId),
                ),
            ),
        )
        periodButton.message = periodName(conditions.recentOnly)
        periodButton.setTooltip(
            tooltip = Tooltip.create(
                ControlTooltip.options(
                    description = Component.translatable(MinecraftStatisticsScreenKeys.PERIOD_TOOLTIP),
                    labels = PERIODS.map(::periodName),
                    currentIndex = PERIODS.indexOf(conditions.recentOnly),
                    hints = CycleButtonInput.hintTexts(optionCount = PERIODS.size),
                ),
            ),
        )
        humansButton.message = humansName(conditions.humans)
        humansButton.setTooltip(
            tooltip = Tooltip.create(
                ControlTooltip.options(
                    description = Component.translatable(MinecraftStatisticsScreenKeys.HUMANS_TOOLTIP),
                    labels = StatisticsHumanFilterDto.entries.map(::humansName),
                    currentIndex = conditions.humans.ordinal,
                    hints = CycleButtonInput.hintTexts(optionCount = StatisticsHumanFilterDto.entries.size),
                ),
            ),
        )
        refreshButton.active = canQuery && controller.state.status != HistoryBrowseStatus.Loading
        updateSharing(layout)
    }

    /**
     * 更新公開範圍、查看其他玩家、分享與停止分享。沒有公開與分享狀態時全部隱藏。
     *
     * @param layout 目前版面。
     */
    private fun updateSharing(layout: PlayerStatisticsLayout) {
        val sharing = controller.state.sharing
        listOf(visibilityButton, browseButton, shareButton).forEach { it.visible = sharing != null }
        val time = now()
        val remaining = sharing?.remaining(time)
        stopSharingButton.visible = remaining != null
        if (sharing == null) return
        val offset = contentOffset(layout)
        visibilityButton.setPosition(layout.visibility.x, offset + layout.visibility.y)
        browseButton.setPosition(layout.browse.x, offset + layout.browse.y)
        val idle = !controller.state.isChangingSharing
        visibilityButton.active = idle
        visibilityButton.message = visibilityName(sharing.isPublic)
        visibilityButton.setTooltip(
            tooltip = Tooltip.create(
                ControlTooltip.options(
                    description = Component.translatable(MinecraftStatisticsScreenKeys.VISIBILITY_TOOLTIP),
                    labels = VISIBILITIES.map(::visibilityName),
                    currentIndex = VISIBILITIES.indexOf(sharing.isPublic),
                    hints = CycleButtonInput.hintTexts(optionCount = VISIBILITIES.size),
                ),
            ),
        )
        stopSharingButton.active = idle
        val cooldown = sharing.cooldownSeconds(time)
        shareButton.active = idle && sharing.sharingEnabled && cooldown == 0 && shown != null && controller.state.status == HistoryBrowseStatus.Ready
        shareButton.message = if (cooldown > 0) Component.translatable(MinecraftStatisticsScreenKeys.SHARE_COOLDOWN, cooldown) else Component.translatable(MinecraftStatisticsScreenKeys.SHARE)
        shareButton.setTooltip(
            tooltip = Tooltip.create(
                when {
                    !sharing.sharingEnabled -> Component.translatable(MinecraftStatisticsScreenKeys.SHARE_DISABLED_TOOLTIP)
                    shown == null -> emptyText()
                    remaining != null -> Component.translatable(MinecraftStatisticsScreenKeys.SHARE_ACTIVE_TOOLTIP, ceilMinutes(remaining))
                    cooldown > 0 -> Component.translatable(MinecraftStatisticsScreenKeys.SHARE_COOLDOWN_TOOLTIP, cooldown)
                    sharing.isPublic -> Component.translatable(MinecraftStatisticsScreenKeys.SHARE_TOOLTIP)
                    else -> Component.translatable(MinecraftStatisticsScreenKeys.SHARE_PRIVATE_TOOLTIP, ceilMinutes(sharing.shareDuration))
                },
            ),
        )
    }

    /** 以分鐘表示的時間，不足一分鐘算一分鐘。 */
    private fun ceilMinutes(duration: Duration): Int = ceil(duration.toDouble(DurationUnit.MINUTES)).toInt()

    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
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
        renderCards(context, layout, pointerX, pointerY, delta)
        renderWidgets(context, pointerX, pointerY, delta)
        val statistics = shown
        if (!scrolling.isDragging && pointerY in layout.contentTop until layout.contentBottom) {
            val contentY = pointerY - contentOffset(layout)
            val lines = tileTooltip
                ?: badges.tooltip(layout.badges, controller.state, pointerX = pointerX, pointerY = contentY)
                ?: statistics?.let { cards.tooltip(layout, it, pointerX = pointerX, pointerY = contentY) ?: wins.tooltip(layout, pointerX = pointerX, pointerY = contentY) }
            lines?.let { context.renderComponentTooltip(font, it, mouseX, mouseY) }
        }
        dropdown.render(context, font, height, mouseX, mouseY)
    }

    /** 內容上界扣掉捲動偏移的 Y 座標。 */
    private fun contentOffset(layout: PlayerStatisticsLayout): Int = layout.contentTop - scrolling.offset.toInt()

    /** 內容的總高度。沒有對局數據時只有玩家卡片與說明。 */
    private fun cardsHeight(layout: PlayerStatisticsLayout): Int = if (shown == null) layout.headline.bottom else layout.cardsHeight

    /** 這一格畫面中游標所指牌的說明。沒有指向牌時為 null。 */
    private var tileTooltip: List<Component>? = null

    /** 繪製可捲動的卡片與捲軸。 */
    private fun renderCards(context: GuiCanvas, layout: PlayerStatisticsLayout, pointerX: Int, pointerY: Int, delta: Float) {
        val contentHeight = cardsHeight(layout)
        scrolling.clamp(layout = layout, contentHeight = contentHeight)
        val offset = contentOffset(layout)
        val statistics = shown
        tileTooltip = null
        context.enableScissor(layout.frame.contentLeft, layout.contentTop, layout.frame.contentRight, layout.contentBottom)
        cards.renderPlayer(
            context = context,
            layout = layout,
            offset = offset,
            playerId = playerId,
            name = Component.literal(controller.state.response?.playerName ?: playerName.orEmpty()),
            detail = if (controller.showsPreviousConditions) Component.translatable(MinecraftHistoryScreenKeys.LOADING) else controller.state.response?.statistics?.let(::totalsText),
            note = accessNote(),
        )
        badges.render(
            context = context,
            row = layout.badges,
            offset = offset,
            state = controller.state,
            pointerX = pointerX,
            pointerY = if (pointerY in layout.contentTop until layout.contentBottom) pointerY else OUTSIDE,
        )
        if (controller.state.sharing != null) {
            context.drawString(font, VISIBILITY_LABEL, layout.visibilityLabelX, offset + layout.visibility.y + layout.labelInset, ScreenRendering.TEXT_COLOR)
            val inContent = pointerY in layout.contentTop until layout.contentBottom
            listOf(visibilityButton, browseButton).forEach { it.render(context, pointerX, if (inContent) pointerY else OUTSIDE, delta) }
        }
        if (statistics == null) {
            context.drawCenteredString(font, emptyText(), width / 2, offset + layout.headline.y + EMPTY_OFFSET, ScreenRendering.TEXT_COLOR)
        } else {
            cards.renderStatistics(context, layout, offset, statistics)
            val inContent = !scrolling.isDragging && pointerY in layout.contentTop until layout.contentBottom
            tileTooltip = winContent()?.let { wins.render(context, layout, offset, it, pointerX, if (inContent) pointerY else OUTSIDE) }
            // 新條件的結果還沒回來，數字仍屬於上一次的條件。
            if (controller.showsPreviousConditions) {
                context.fill(layout.frame.contentLeft, offset + layout.headline.y, layout.frame.contentRight, offset + layout.cardsHeight, PREVIOUS_CONTENT_SHADE)
            }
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

    /** 可以查看其他玩家的理由。查看自己或公開的玩家時為 null。 */
    private fun accessNote(): Component? = when (controller.state.response?.access) {
        StatisticsAccessDto.SHARED -> Component.translatable(MinecraftStatisticsScreenKeys.VIEWING_SHARED)
        StatisticsAccessDto.ADMIN -> Component.translatable(MinecraftStatisticsScreenKeys.VIEWING_ADMIN)
        StatisticsAccessDto.OWN, StatisticsAccessDto.PUBLIC, null -> null
    }

    /** 工具列下方的狀態文字：查詢失敗的原因、正在由牌譜補算，或伺服器沒有記錄。沒有時為 null。 */
    private fun statusText(): Component? {
        val state = controller.state
        val status = state.status
        return when {
            state.accessLost -> Component.translatable(if (openedFromShare) MinecraftStatisticsScreenKeys.SHARE_EXPIRED else MinecraftStatisticsScreenKeys.NOT_PUBLIC)
            status is HistoryBrowseStatus.Failed -> Component.translatable(status.reason.statisticsTranslationKey)
            state.response?.importInProgress == true -> Component.translatable(MinecraftStatisticsScreenKeys.IMPORTING)
            state.response?.recordingEnabled == false -> Component.translatable(MinecraftStatisticsScreenKeys.RECORDING_OFF)
            else -> null
        }
    }

    /**
     * 點擊徽章或「+N」。
     *
     * @param layout 目前版面。
     * @param x 水平座標。
     * @param y 垂直座標，以內容上界為 0。
     * @return 點到可以操作的徽章或按鈕時為 true。
     */
    private fun clickBadges(layout: PlayerStatisticsLayout, x: Double, y: Double): Boolean {
        if (layout.badges.toggle?.contains(x, y) == true) {
            badgesExpanded = !badgesExpanded
            return true
        }
        val badge = layout.badges.badgeAt(x, y)?.let(controller.state.badges::getOrNull) ?: return false
        if (!controller.state.canPinBadges) return false
        controller.toggleBadgePin(badge.id)
        return true
    }

    /**
     * 自動測試用：徽章或「+N」目前的位置與說明。
     *
     * @param badgeId 進度的識別碼。null 時為「+N」或收合按鈕。
     * @return 位置與說明。沒有顯示時為 null。
     */
    @MahjongCraftPlatformApi
    fun automationBadge(badgeId: String?): PlayerStatisticsScreenController.AutomationBadge? {
        val layout = layout
        val row = layout.badges
        val bounds = if (badgeId == null) {
            row.toggle
        } else {
            controller.state.badges.take(row.shownCount).indexOfFirst { it.id == badgeId }.takeIf { it >= 0 }?.let(row::badge)
        } ?: return null
        val x = bounds.x + bounds.width / 2
        val y = bounds.y + bounds.height / 2
        return PlayerStatisticsScreenController.AutomationBadge(
            x = x,
            y = contentOffset(layout) + y,
            tooltip = badges.tooltip(row, controller.state, pointerX = x, pointerY = y).orEmpty().map { it.string },
        )
    }

    /** 展開或收合和牌條目達成次數。 */
    private fun togglePatterns() {
        patternsExpanded = !patternsExpanded
    }

    /** 自動測試用：展開和牌條目達成次數並捲到最下方。 */
    @MahjongCraftPlatformApi
    fun automationShowPatterns() {
        patternsExpanded = true
        val layout = layout
        scrolling.scrollBy(amount = -Double.MAX_VALUE, layout = layout, contentHeight = cardsHeight(layout))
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

    override fun mouseButtonPressed(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (dropdown.mouseClicked(font, height, mouseX, mouseY, button)) return true
        val layout = layout
        val overScrollbar = layout.frame.isOverScrollbar(mouseX = mouseX, mouseY = mouseY, top = layout.contentTop, bottom = layout.contentBottom)
        if (button == 0 && overScrollbar && scrolling.press(mouseY = mouseY, layout = layout, contentHeight = cardsHeight(layout))) return true
        val inContent = mouseY >= layout.contentTop && mouseY < layout.contentBottom
        if (button == 0 && inContent && clickBadges(layout, mouseX, mouseY - contentOffset(layout))) return true
        if (button == 0 && inContent && layout.patternsHeader?.contains(mouseX, mouseY - contentOffset(layout)) == true) {
            togglePatterns()
            return true
        }
        return super.mouseButtonPressed(mouseX, mouseY, button)
    }

    override fun mouseButtonDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        if (dropdown.isOpen) return true
        val layout = layout
        if (button == 0 && scrolling.drag(mouseY = mouseY, layout = layout, contentHeight = cardsHeight(layout))) return true
        return super.mouseButtonDragged(mouseX, mouseY, button, deltaX, deltaY)
    }

    override fun mouseButtonReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val handled = button == 0 && scrolling.release()
        return handled || super.mouseButtonReleased(mouseX, mouseY, button)
    }

    /** 結束捲軸拖曳。 */
    override fun endPointerDrags() {
        scrolling.release()
    }

    override fun keyboardKeyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean = dropdown.keyPressed(font, height, keyCode) || super.keyboardKeyPressed(keyCode, scanCode, modifiers)

    /** 下拉清單展開時，暫停底層控制項的提示框。 */
    override val hidesTooltips: Boolean get() = dropdown.isOpen

    override fun isPauseScreen(): Boolean = false

    override fun onClose() {
        gameClient?.setScreen(returnScreen)
    }

    /**
     * 決定和牌內容的條件。
     *
     * @property statistics 顯示的對局數據。
     * @property contentWidth 內容寬度。
     * @property expanded 是否展開和牌條目。
     */
    private class WinsKey(val statistics: PlayerStatisticsDto, val contentWidth: Int, val expanded: Boolean) {
        /** 是否為同一份數據、寬度與展開狀態。 */
        fun isSameAs(other: WinsKey): Boolean = statistics === other.statistics && contentWidth == other.contentWidth && expanded == other.expanded
    }

    /** 畫面使用的標籤與尺寸。 */
    private companion object {
        /** 規則選擇器的識別值。 */
        const val RULE_SELECTOR_KEY = "rule"

        /** 對局範圍的選項，依切換順序排列。 */
        val PERIODS = listOf(false, true)

        /** 公開範圍的選項，依切換順序排列。 */
        val VISIBILITIES = listOf(false, true)

        /** 分享按鈕在底部按鈕列的位置。 */
        const val SHARE_SLOT = 0

        /** 停止分享按鈕在底部按鈕列的位置。 */
        const val STOP_SHARING_SLOT = 1

        /** 游標不在內容區時傳給按鈕的座標，避免顯示停留效果。 */
        const val OUTSIDE = -1

        /** 蓋在上一次條件的數字上的底色。 */
        const val PREVIOUS_CONTENT_SHADE: Int = 0xA0000000.toInt()

        /** 說明文字與玩家卡片下方的距離。 */
        const val EMPTY_OFFSET = 12

        /** 「規則」標籤。 */
        val RULE_LABEL: Component = Component.translatable(MinecraftStatisticsScreenKeys.RULE)

        /** 「範圍」標籤。 */
        val PERIOD_LABEL: Component = Component.translatable(MinecraftStatisticsScreenKeys.PERIOD)

        /** 「公開範圍」標籤。 */
        val VISIBILITY_LABEL: Component = Component.translatable(MinecraftStatisticsScreenKeys.VISIBILITY)

        /** 「對手」標籤。 */
        val HUMANS_LABEL: Component = Component.translatable(MinecraftStatisticsScreenKeys.HUMANS)
    }
}
