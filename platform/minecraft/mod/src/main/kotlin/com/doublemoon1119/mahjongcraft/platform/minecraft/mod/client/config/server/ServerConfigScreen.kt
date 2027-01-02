package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponse
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponseResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSettingCategory
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSettingInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row.ConfigRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row.ConfigRowControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen.appendValueChange
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ControlTooltip
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScrollingTabs
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.SettingsFooterButtons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.UnsavedChangesConfirmationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.MarqueeState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.CenteredIntegerEditBox
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.MultiChoiceScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.isShiftHeld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.nameText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.valueText
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftControlTooltipKeys
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * 調整伺服器設定的畫面。開啟時向伺服器要求目前的設定，按下套用後才送出修改。
 *
 * 伺服器沒有接受修改時保留輸入並說明原因。設定已在別處改變時，要先按復原取得目前的設定。
 *
 * @property parent 返回時顯示的畫面。null 表示關回遊戲。
 * @property requests 送出要求並配對回覆。
 * @property ruleNames 規則的名稱。
 */
class ServerConfigScreen internal constructor(
    private val parent: Screen?,
    private val requests: ClientServerConfigRequests,
    private val ruleNames: RuleModuleDisplayNameRegistry,
) : MahjongScreen(Component.translatable(MinecraftServerConfigScreenKeys.TITLE)) {
    /** 還沒套用的設定。還沒收到伺服器的設定，或沒有權限時為 null。 */
    var draft: ServerConfigDraft? = null
        private set

    /** 最近一次要求沒有成功的原因。 */
    var error: Component? = null
        private set

    /** 草稿是否必須重新讀取後才能套用。 */
    private var needsReload = false

    /** 套用完成後是否關閉畫面。 */
    private var closeAfterApply = false

    /** 是否已要求過設定，從其他畫面返回時不再重複要求。 */
    private var requested = false

    /** 目前顯示的分類。 */
    private var category = ServerConfigSettingCategory.ROOM

    /** 目前分類的垂直捲動狀態。 */
    private val rowScroll = ScrollState()

    /** 分類頁籤列。 */
    private val tabs = ScrollingTabs { count, scroll -> layout().tabStrip(count, scroll) }

    /** 底部狀態文字的跑馬燈進度。 */
    private val statusMarquee = MarqueeState()

    /** 下一個 tick 是否重建控制項。 */
    private var rebuildRequested = false

    /** 底部的重設、復原、套用與完成按鈕。 */
    private var footerButtons: List<Button> = emptyList()

    /** 是否可以修改與套用目前的草稿。 */
    private val editable: Boolean
        get() = draft != null && !needsReload && !requests.isPending

    override fun init() {
        if (!requested) {
            requested = true
            requests.request()
        }
        tabs.create(
            labels = ServerConfigSettingCategory.entries.map { Component.translatable(it.translationKey) },
            selectedIndex = category.ordinal,
        ) { show(ServerConfigSettingCategory.entries[it]) }.forEach(::addRenderableWidget)
        addFieldControls(layout())
        addFooter(layout())
        refreshFooter()
    }

    /** 畫面不暫停單人世界，否則伺服器不會處理要求。 */
    override fun isPauseScreen(): Boolean = false

    /** 顯示 [selected] 分類的設定。 */
    fun show(selected: ServerConfigSettingCategory) {
        category = selected
        rowScroll.reset()
        rebuildRequested = true
    }

    /** 有還沒套用的變更時先詢問。等待伺服器套用時不離開。 */
    override fun onClose() {
        val current = draft
        when {
            current != null && requests.isPending -> Unit
            current == null || !current.hasChanges -> close()
            else -> gameClient?.setScreen(
                UnsavedChangesConfirmationScreen(
                    previousScreen = this,
                    onApply = {
                        gameClient?.setScreen(this)
                        apply(closeAfterApply = true)
                    },
                    onDiscard = ::close,
                    changesPreview = differenceText(current),
                ),
            )
        }
    }

    /** 放棄等待中的要求並返回。 */
    private fun close() {
        requests.clear()
        gameClient?.setScreen(parent)
    }

    override fun tick() {
        super.tick()
        requests.takeReply()?.let(::receive)
        if (rebuildRequested) {
            rebuildRequested = false
            rebuildWidgets()
        }
    }

    /**
     * 處理要求的結果。
     *
     * @param reply 伺服器的回覆，或等不到回覆。
     */
    private fun receive(reply: ServerConfigReply) {
        rebuildRequested = true
        val closing = closeAfterApply
        closeAfterApply = false
        val response = (reply as? ServerConfigReply.Received)?.response
        if (response == null) {
            needsReload = true
            error = Component.translatable(MinecraftServerConfigScreenKeys.NO_REPLY)
            return
        }
        when (response.result) {
            ServerConfigResponseResult.ACCEPTED -> {
                load(response)
                if (closing) close()
            }
            ServerConfigResponseResult.NO_PERMISSION -> fail(MinecraftServerConfigScreenKeys.NO_PERMISSION)
            ServerConfigResponseResult.STALE -> fail(MinecraftClientConfigScreenKeys.DRAFT_STALE)
            ServerConfigResponseResult.FILE_CHANGED -> fail(MinecraftServerConfigScreenKeys.FILE_CHANGED)
            ServerConfigResponseResult.CONFIRMATION_REQUIRED -> confirm(closing)
            ServerConfigResponseResult.FAILED -> error = Component.translatable(MinecraftServerConfigScreenKeys.FAILED, response.detail)
        }
    }

    /** 以 [response] 的設定建立沒有變更的草稿。 */
    private fun load(response: ServerConfigResponse) {
        draft = ServerConfigDraft(
            baseline = ServerConfigSetting.entries.associateWith { response.values.getValue(it.id) },
            ruleModuleIds = response.ruleModuleIds,
        )
        needsReload = false
        error = null
    }

    /** 顯示 [translationKey] 的原因，重新讀取前不能再套用。 */
    private fun fail(translationKey: String) {
        needsReload = true
        error = Component.translatable(translationKey)
    }

    /**
     * 送出草稿的修改。有無法復原的後果時先確認。
     *
     * @param closeAfterApply 套用完成後是否關閉畫面。
     */
    private fun apply(closeAfterApply: Boolean) {
        val current = draft ?: return
        if (!editable) return
        current.invalidSetting?.let { invalid ->
            error = Component.translatable(MinecraftServerConfigScreenKeys.INVALID_NUMBER, invalid.nameText)
            return
        }
        if (current.warningKeys.isEmpty()) submit(closeAfterApply = closeAfterApply, confirmed = false) else confirm(closeAfterApply)
    }

    /** 說明草稿的後果，確認後送出。[closeAfterApply] 為套用完成後是否關閉畫面。 */
    private fun confirm(closeAfterApply: Boolean) {
        val warnings = draft?.warningKeys.orEmpty().map(Component::translatable)
        gameClient?.setScreen(
            ServerConfigConfirmationScreen(previousScreen = this, warnings = warnings) {
                gameClient?.setScreen(this)
                submit(closeAfterApply = closeAfterApply, confirmed = true)
            },
        )
    }

    /**
     * 把草稿的修改送到伺服器。
     *
     * @param closeAfterApply 套用完成後是否關閉畫面。
     * @param confirmed 是否已確認後果。
     */
    private fun submit(closeAfterApply: Boolean, confirmed: Boolean) {
        val current = draft ?: return
        this.closeAfterApply = closeAfterApply
        error = null
        requests.request(baseline = current.baseline, changes = current.changes, confirmed = confirmed)
        rebuildRequested = true
    }

    /** 放棄輸入。草稿不能再套用時重新讀取伺服器的設定。 */
    private fun undo() {
        val current = draft
        error = null
        if (needsReload || current == null) {
            requests.request()
        } else {
            draft = ServerConfigDraft(baseline = current.baseline, ruleModuleIds = current.ruleModuleIds)
        }
        rebuildRequested = true
    }

    /** 記錄一次輸入。[change] 修改草稿。 */
    private fun edit(change: (ServerConfigDraft) -> Unit) {
        draft?.let(change)
        error = null
        refreshFooter()
    }

    /** 建立 [layout] 中看得到的各列控制項。 */
    private fun addFieldControls(layout: FormScreenLayout) {
        val current = draft ?: return
        val rows = rows(current)
        rowScroll.clamp(rows.size - layout.visibleFieldCount)
        rows.drop(rowScroll.index).take(layout.visibleFieldCount).forEachIndexed { index, row ->
            val y = layout.fieldControlY(layout.fieldRowTop(index))
            when (row) {
                is ServerConfigRow.Standard -> ConfigRowControls.create(
                    row = row.row,
                    x = layout.controlLeft,
                    y = y,
                    width = layout.controlWidth,
                    height = FormScreenLayout.BUTTON_HEIGHT,
                    active = editable && row.unavailableReason == null,
                ).forEach { control ->
                    addRenderableWidget(control)
                    row.unavailableReason?.let { control.setTooltip(Tooltip.create(ControlTooltip.description((row.row as? ConfigRow.Toggle)?.description ?: row.name, notice = it))) }
                }
                is ServerConfigRow.Number -> addNumberControls(row, current, layout, y)
                is ServerConfigRow.Rules -> addRulesControl(row, current, layout, y)
            }
        }
    }

    /**
     * 建立開放規則的按鈕，按下後開啟與房間設定相同的多選畫面。
     *
     * @param row 開放規則的列。
     * @param current 目前的草稿。
     * @param layout 設定頁版面。
     * @param y 控制項上界。
     */
    private fun addRulesControl(row: ServerConfigRow.Rules, current: ServerConfigDraft, layout: FormScreenLayout, y: Int) {
        val open = current.openRules
        val label = if (current.isEveryRuleOpen) row.setting.valueText(ServerConfigSettingInput.Rules.ALL) else Component.translatable(MinecraftRoomScreenKeys.SELECTED_COUNT, open.size)
        val button = RestartableMarqueeButtonWidget.builder(label) { openRuleSelection(row, current) }
            .dimensions(layout.controlLeft, y, layout.controlWidth, FormScreenLayout.BUTTON_HEIGHT)
            .build()
        button.active = editable && current.ruleModuleIds.isNotEmpty()
        button.setTooltip(
            tooltip = Tooltip.create(
                ControlTooltip.options(
                    description = Component.translatable(row.setting.descriptionKey),
                    options = current.ruleModuleIds.map { ControlTooltip.Option(label = ruleNames.nameText(it), current = it in open) },
                    hints = if (button.active) ControlTooltip.chooseHints() else emptyList(),
                    title = Component.translatable(MinecraftControlTooltipKeys.OPTIONS_SELECTED, open.size, MINIMUM_OPEN_RULES, current.ruleModuleIds.size),
                ),
            ),
        )
        addRenderableWidget(button)
    }

    /** 開啟 [row] 的多選畫面，完成時寫回草稿 [current]。 */
    private fun openRuleSelection(row: ServerConfigRow.Rules, current: ServerConfigDraft) {
        gameClient?.setScreen(
            MultiChoiceScreen(
                parent = this,
                fieldName = row.setting.nameKey,
                fieldDescriptionKey = row.setting.descriptionKey,
                editor = GameConfigEditorSpec.MultiChoice(
                    optionIds = current.ruleModuleIds,
                    minimumCount = MINIMUM_OPEN_RULES,
                    optionTranslationKeys = current.ruleModuleIds.mapNotNull { id -> ruleNames.find(id)?.let { id to it } }.toMap(),
                ),
                initialSelection = current.openRules,
            ) { selected ->
                edit { it.selectRules(selected) }
                gameClient?.setScreen(this)
            },
        )
    }

    /**
     * 建立整數的輸入框與兩側的加減按鈕。
     *
     * @param row 整數設定。
     * @param current 目前的草稿。
     * @param layout 設定頁版面。
     * @param y 控制項上界。
     */
    private fun addNumberControls(row: ServerConfigRow.Number, current: ServerConfigDraft, layout: FormScreenLayout, y: Int) {
        val active = editable && row.unavailableReason == null
        val tooltip = Tooltip.create(numberTooltip(row, active))
        val steps = listOf(false, true).map { upward ->
            addRenderableWidget(
                RestartableMarqueeButtonWidget.builder(Component.literal(if (upward) "+" else "−")) {
                    val value = (current.valueOf(row.setting) ?: current.baseline.getValue(row.setting)).toLong()
                    edit { it.set(row.setting, row.next(current = value, upward = upward, shiftHeld = isShiftHeld()).toString()) }
                    rebuildRequested = true
                }.dimensions(
                    x = if (upward) layout.integerPlusX else layout.integerMinusX,
                    y = y,
                    width = FormScreenLayout.INTEGER_BUTTON_WIDTH,
                    height = FormScreenLayout.BUTTON_HEIGHT,
                ).build().also { it.setTooltip(tooltip) },
            )
        }
        val field = addRenderableWidget(
            CenteredIntegerEditBox(
                fieldTextRenderer = font,
                x = layout.integerTextX,
                y = y,
                width = layout.integerTextWidth,
                height = FormScreenLayout.BUTTON_HEIGHT,
                narration = row.name,
            ),
        )

        /** 依目前輸入更新文字顏色與加減按鈕。 */
        fun refresh() {
            val value = current.valueOf(row.setting)
            field.setTextColor(if (value == null) ScreenRendering.ERROR_TEXT_COLOR else ScreenRendering.TEXT_COLOR)
            steps.first().active = active && value != row.input.range.first.toString()
            steps.last().active = active && value != row.input.range.last.toString()
        }
        // 不依範圍限制長度，貼上過大的數字時不會被截成另一個可以接受的值。
        field.value = current.textOf(row.setting)
        field.setEditable(active)
        field.active = active
        field.setTextColorUneditable(ScreenRendering.MUTED_TEXT_COLOR)
        field.setTooltip(tooltip)
        refresh()
        field.setResponder { text ->
            edit { it.set(row.setting, text) }
            refresh()
        }
    }

    /** 整數設定 [row] 的說明、範圍與操作方式。[active] 為是否可以操作。 */
    private fun numberTooltip(row: ServerConfigRow.Number, active: Boolean): Component {
        val minimum = Component.literal(row.input.range.first.toString())
        return ControlTooltip.range(
            description = Component.translatable(row.setting.descriptionKey),
            range = ControlTooltip.rangeText(minimum = minimum, maximum = Component.literal(row.input.range.last.toString())),
            hints = if (active) {
                ControlTooltip.integerHints(
                    step = Component.literal(row.input.step.toString()),
                    shiftStep = Component.literal(row.shiftStep.toString()),
                    minimum = minimum,
                )
            } else {
                emptyList()
            },
            notice = row.unavailableReason,
        )
    }

    /** 建立 [layout] 底部等寬的重設、復原、套用與完成按鈕。 */
    private fun addFooter(layout: FormScreenLayout) {
        val footer = layout.footer(SettingsFooterButtons.COUNT)
        footerButtons = listOf<Pair<String, () -> Unit>>(
            MinecraftClientConfigScreenKeys.RESET_DEFAULTS to {
                edit(ServerConfigDraft::resetToDefaults)
                rebuildRequested = true
            },
            MinecraftClientConfigScreenKeys.UNDO to ::undo,
            MinecraftClientConfigScreenKeys.APPLY to { apply(closeAfterApply = false) },
            MinecraftClientConfigScreenKeys.DONE to { if (editable && draft?.hasChanges == true) apply(closeAfterApply = true) else onClose() },
        ).mapIndexed { index, (key, action) ->
            addRenderableWidget(
                RestartableMarqueeButtonWidget.builder(Component.translatable(key)) { action() }
                    .dimensions(footer.buttonX(index), layout.footerY, footer.buttonWidth(index), FormScreenLayout.BUTTON_HEIGHT)
                    .build(),
            )
        }
    }

    /** 依草稿更新底部按鈕能不能按，以及套用與復原的變更清單。 */
    private fun refreshFooter() {
        if (footerButtons.isEmpty()) return
        val current = draft
        val changed = current?.hasChanges == true
        val changes = current?.takeIf { it.changes.isNotEmpty() }?.let { Tooltip.create(differenceText(it)) }
        footerButtons[SettingsFooterButtons.RESET].active = editable && current?.differsFromDefaults == true
        footerButtons[SettingsFooterButtons.UNDO].also {
            it.active = !requests.isPending && (needsReload || changed)
            it.setTooltip(changes)
        }
        footerButtons[SettingsFooterButtons.APPLY].also {
            it.active = editable && changed
            it.setTooltip(changes)
        }
        footerButtons[SettingsFooterButtons.DONE].active = current == null || !requests.isPending
    }

    /** 列出 [current] 改過的設定。 */
    private fun differenceText(current: ServerConfigDraft): Component {
        val text = Component.translatable(MinecraftClientConfigScreenKeys.CONFIG_CHANGES).withStyle(ChatFormatting.GOLD)
        current.changes.forEach { (setting, value) ->
            text.appendValueChange(name = setting.nameText, from = setting.valueText(current.baseline.getValue(setting)), to = setting.valueText(value))
        }
        return text
    }

    /** 列出 [current] 在目前分類的各列。一般不需要調整的設定排在最後，以標題隔開。 */
    private fun rows(current: ServerConfigDraft): List<ServerConfigRow> {
        val (advanced, standard) = ServerConfigSetting.entries.filter { it.category == category }.partition { it.isAdvanced }
        val heading = ServerConfigRow.Standard(ConfigRow.Heading(Component.translatable(MinecraftServerConfigScreenKeys.HEADING_ADVANCED)))
        return standard.flatMap { rows(it, current) } + listOfNotNull(heading.takeIf { advanced.isNotEmpty() }) + advanced.flatMap { rows(it, current) }
    }

    /** 建立 [setting] 在 [current] 中的列。 */
    private fun rows(setting: ServerConfigSetting, current: ServerConfigDraft): List<ServerConfigRow> {
        val description = Component.translatable(setting.descriptionKey)
        return when (val input = setting.input) {
            ServerConfigSettingInput.Toggle -> {
                val enabled = current.valueOf(setting) == ServerConfigSettingInput.Toggle.ON
                listOf(
                    element = ServerConfigRow.Standard(
                        row = ConfigRow.Toggle(name = setting.nameText, description = description, enabled = { enabled }, toggle = {
                            edit { it.set(setting, ServerConfigSettingInput.Toggle.of(!enabled)) }
                            rebuildRequested = true
                        }),
                    ),
                )
            }
            is ServerConfigSettingInput.Choice -> {
                val options = input.options.keys.toList()
                listOf(
                    element = ServerConfigRow.Standard(
                        row = ConfigRow.Choice(
                            name = setting.nameText,
                            description = description,
                            labels = options.map(setting::valueText),
                            selected = options.indexOf(current.valueOf(setting)),
                            select = { index ->
                                edit { it.set(setting, options[index]) }
                                rebuildRequested = true
                            },
                        ),
                    ),
                )
            }
            is ServerConfigSettingInput.Number -> listOf(ServerConfigRow.Number(setting = setting, input = input, unavailableReason = unavailableReason(setting, current)))
            ServerConfigSettingInput.Rules -> listOf(ServerConfigRow.Rules(setting))
        }
    }

    /** [setting] 在 [current] 中沒有作用的原因。有作用時為 null。 */
    private fun unavailableReason(setting: ServerConfigSetting, current: ServerConfigDraft): Component? = Component.translatable(MinecraftServerConfigScreenKeys.TIMEOUT_UNUSED).takeIf { current.isUnused(setting) }

    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        renderScreenBackground(context, mouseX, mouseY, delta)
        renderContentBackground(context)
        val layout = layout()
        ScreenRendering.title(context, font, title, width)
        ScreenRendering.tabLine(context, tabs.strip(ServerConfigSettingCategory.entries.size))
        val hoveredLabel = renderLabels(context, layout, mouseX, mouseY)
        status()?.let { (message, color) ->
            ScreenRendering.status(
                context = context,
                textRenderer = font,
                layout = layout,
                message = message,
                color = color,
                marquee = statusMarquee,
                mouseX = mouseX,
                mouseY = mouseY,
            )
        }
        VerticalScrollbar.render(context, layout.scrollbarLeft, layout.scrollbar(rowCount(), rowScroll.index))
        renderWidgets(context, mouseX, mouseY, delta)
        hoveredLabel?.let { context.renderTooltip(font, it, mouseX, mouseY) }
    }

    /** 底部的狀態文字與顏色。沒有要說明的狀態時為 null。 */
    private fun status(): Pair<Component, Int>? = when {
        requests.isPending && closeAfterApply -> Component.translatable(MinecraftServerConfigScreenKeys.APPLYING) to ScreenRendering.TEXT_COLOR
        requests.isPending && draft?.hasChanges == true && !needsReload ->
            Component.translatable(MinecraftServerConfigScreenKeys.APPLYING) to ScreenRendering.TEXT_COLOR
        requests.isPending -> Component.translatable(MinecraftServerConfigScreenKeys.LOADING) to ScreenRendering.TEXT_COLOR
        else -> error?.let { it to ScreenRendering.ERROR_TEXT_COLOR }
    }

    /**
     * 繪製各列的名稱。
     *
     * @param context 畫面繪製環境。
     * @param layout 設定頁版面。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 游標下被截斷的名稱全文。沒有時為 null。
     */
    private fun renderLabels(context: GuiCanvas, layout: FormScreenLayout, mouseX: Int, mouseY: Int): Component? {
        val current = draft ?: return null
        return rows(current).drop(rowScroll.index).take(layout.visibleFieldCount).mapIndexedNotNull { index, row ->
            val heading = (row as? ServerConfigRow.Standard)?.row is ConfigRow.Heading
            if (!heading) layout.fieldStripe(index).renderIfStriped(context, rowScroll.index + index)
            ScreenRendering.label(
                context = context,
                textRenderer = font,
                label = row.name,
                x = layout.contentLeft,
                y = layout.fieldLabelY(layout.fieldRowTop(index)),
                maximumWidth = if (heading) layout.contentWidth else layout.labelWidth,
                mouseX = mouseX,
                mouseY = mouseY,
                color = if (heading) ScreenRendering.SECTION_TEXT_COLOR else ScreenRendering.TEXT_COLOR,
            )
        }.lastOrNull()
    }

    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        if (tabs.mouseScrolled(ServerConfigSettingCategory.entries.size, mouseX, mouseY, amount)) return true
        if (rowScroll.scrollBy(amount, scrollbar().maximumScroll)) {
            rebuildRequested = true
            return true
        }
        return super.mouseWheelScrolled(mouseX, mouseY, amount)
    }

    override fun mouseButtonPressed(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val scrollbar = scrollbar()
        val onScrollbar = scrollbar.maximumScroll > 0 && layout().isOverScrollbar(mouseX, mouseY)
        return rowScroll.handlePress(button, onScrollbar, mouseY, scrollbar) { rebuildRequested = true } || super.mouseButtonPressed(mouseX, mouseY, button)
    }

    override fun mouseButtonDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean = rowScroll.handleDrag(button, mouseY, ::scrollbar) { rebuildRequested = true } || super.mouseButtonDragged(mouseX, mouseY, button, deltaX, deltaY)

    /** 結束設定列表的捲軸拖曳。 */
    override fun endPointerDrags() {
        rowScroll.endDrag()
    }

    override fun mouseButtonReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        rowScroll.endDrag()
        return super.mouseButtonReleased(mouseX, mouseY, button)
    }

    /** 目前分類的捲軸。 */
    private fun scrollbar() = layout().scrollbar(rowCount(), rowScroll.index)

    /** 目前分類的列數。還沒收到設定時為 0。 */
    private fun rowCount(): Int = draft?.let { rows(it).size } ?: 0

    /** 依目前視窗尺寸建立設定頁版面。 */
    private fun layout(): FormScreenLayout = FormScreenLayout(
        windowWidth = width,
        windowHeight = height,
        hasPageSwitch = false,
        hasRuleRow = false,
    )

    private companion object {
        /** 至少要開放的規則數。 */
        const val MINIMUM_OPEN_RULES = 1
    }
}
