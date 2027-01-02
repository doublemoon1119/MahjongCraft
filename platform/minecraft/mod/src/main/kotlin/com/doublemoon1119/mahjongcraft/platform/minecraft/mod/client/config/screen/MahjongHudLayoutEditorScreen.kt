package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudBounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudPreviewScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ControlTooltip
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CycleButtonInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOverlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.SettingsFooterButtons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.UnsavedChangesConfirmationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.MarqueeState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.MarqueeText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRendererFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeActionLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeHandArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeHudAreas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeHudLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModePanelScale
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.enclosing
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

/**
 * 原生 HUD 位置編輯器。拖曳只修改草稿，套用時才交由父設定畫面原子保存。
 *
 * - 這個畫面只負責原版 widget 生命週期與繪製。
 * - 狀態轉換（拖曳、選取、草稿比較）委派給 [MahjongHudLayoutEditorModel]。
 * - 工具列與底部按鈕列的排列委派給 [MahjongHudToolbarLayout]。
 * - 上面兩者都不依賴 Minecraft 型別，可以直接以 JVM 測試驗證。
 * - 工具列每個控制項上方有標籤。HUD 與預覽情境以下拉清單選擇。
 * - 預覽情境只有操作面板有。編輯其他 HUD 時選擇器留在原位但停用，提示框說明原因。
 * - 滑鼠模式的頁面以示範牌桌為背景，全部 HUD 都顯示真實內容，可以直接拖曳。
 * - 平常的頁面中，選取中的 HUD 以真實內容的半透明預覽畫在草稿位置（見 [MahjongHudPreviewRenderer]），並在外框旁標示名稱與位置。
 *
 * @property parent 開啟這個編輯器的設定畫面，套用草稿與返回都交由它處理。
 * @param initialLayout 開啟編輯器時的配置，作為草稿與復原基準。
 * @property automaticControlLabels 自動操作狀態面板要呈現的項目名稱，由父畫面決定內容。
 * @property mouseMode 滑鼠模式的個人設定，決定示範牌桌的鏡頭與手牌。
 * @property previewRenderer 以範例內容畫出真實 HUD 並量測其尺寸。
 * @param sceneRenderers 建立示範牌桌的繪製器。
 */
class MahjongHudLayoutEditorScreen(
    private val parent: MahjongClientConfigScreen,
    initialLayout: MahjongHudLayoutConfig,
    private val automaticControlLabels: List<Component>,
    private val mouseMode: MouseModeConfig,
    private val previewRenderer: MahjongHudPreviewRenderer,
    sceneRenderers: GuideSceneRendererFactory,
) : MahjongScreen(Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_TITLE)),
    MahjongHudPreviewScreen {
    /** 編輯器的全部可測試狀態。拖曳、選取、草稿與控制項顯示都由它決定。 */
    private var model = MahjongHudLayoutEditorModel(baseline = initialLayout)

    /** 滑鼠模式頁面的示範牌桌。 */
    private val demoTable = MouseModeDemoTable(MouseModeDemoRound.CALL)

    /** 示範牌桌的繪製器。 */
    private val sceneRenderer = sceneRenderers.create()

    /** 示範牌桌上操作按鈕的位置。還沒計算時為 null。 */
    private var mouseModeActions: MouseModeActionLayout? = null

    /** 其他 HUD 的顯示方式按鈕。滑鼠模式的頁面全部顯示，停用。 */
    private var visibilityButton: Button? = null

    /** 最近一次套用失敗的訊息翻譯鍵。沒有失敗時為 null。 */
    private var applyFailureKey: String? = null

    /** 套用失敗訊息放不下時的跑馬燈進度。 */
    private val applyFailureMarquee = MarqueeState()

    /** 套用按鈕。 */
    private var applyButton: Button? = null

    /** 復原按鈕。 */
    private var undoButton: Button? = null

    /** 重設配置按鈕。 */
    private var resetButton: Button? = null

    /** 目前的工具列與底部按鈕列版面。 */
    private var toolbar = MahjongHudToolbarLayout(screenWidth = 0, screenHeight = 0)

    /** HUD 選擇器的展開清單。 */
    private val dropdown = DropdownOverlay()

    /** 預覽情境按鈕。編輯沒有情境的 HUD 時停用。 */
    private var scenarioButton: Button? = null

    /**
     * 按鈕各自的 tooltip 內容（每個元素一行），於 [renderControls] 結尾統一補畫在最上層。停用的按鈕也顯示，
     * 讓玩家看得到停用的原因。用多行清單而不是單一 Text 內嵌 `\n`，因為 [GuiCanvas.renderTooltip] 的單行版本
     * 不會把 `\n` 拆成新的一行，只會把它當成一個缺字字元畫出來。
     */
    private val toolbarTooltips = mutableMapOf<Button, List<Component>>()

    /** 離開時釋放示範牌桌的預覽實體。 */
    override fun removed() {
        sceneRenderer.close()
        super.removed()
    }

    /** Editor 不暫停單人遊戲或 integrated server。 */
    override fun isPauseScreen(): Boolean = false

    /** 建立工具列控制項與重設、復原、套用與返回按鈕。 */
    override fun init() {
        dropdown.close()
        toolbar = MahjongHudToolbarLayout(screenWidth = width, screenHeight = height)
        addToolbarButtons()
        resetButton = addFooterButton(SettingsFooterButtons.RESET, Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_RESET)) {
            model = model.reset()
            applyFailureKey = null
            refreshButtons()
        }
        undoButton = addFooterButton(SettingsFooterButtons.UNDO, Component.translatable(MinecraftClientConfigScreenKeys.UNDO)) {
            model = model.undo()
            applyFailureKey = null
            refreshButtons()
        }
        applyButton = addFooterButton(SettingsFooterButtons.APPLY, Component.translatable(MinecraftClientConfigScreenKeys.APPLY)) {
            apply(returnAfterSave = false)
        }
        addFooterButton(SettingsFooterButtons.DONE, Component.translatable(MinecraftClientConfigScreenKeys.BACK)) { requestReturn() }
        refreshButtons()
        updateControlVisibility()
    }

    /**
     * 加入底部按鈕。
     *
     * @param index 按鈕順序，見 [SettingsFooterButtons]。
     * @param label 按鈕文字。
     * @param action 按下後的行為。
     * @return 已加入畫面的按鈕。
     */
    private fun addFooterButton(index: Int, label: Component, action: () -> Unit): Button {
        val area = toolbar.footerButton(index)
        return addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(label) { action() }
                .dimensions(area.x, area.y, area.width, area.height)
                .build(),
        )
    }

    /** 建立工具列的頁面、HUD 選擇器、預覽情境、其他 HUD 的顯示方式與隱藏控制項五個控制項。 */
    private fun addToolbarButtons() {
        toolbarTooltips.clear()
        addRenderableWidget(pageSelectorButton(toolbar.control(MahjongHudToolbarLayout.PAGE)))
        addRenderableWidget(hudSelectorButton(toolbar.control(MahjongHudToolbarLayout.HUD)))
        scenarioButton = addRenderableWidget(scenarioSelectorButton(toolbar.control(MahjongHudToolbarLayout.SCENARIO)))
        visibilityButton = addRenderableWidget(visibilitySelectorButton(toolbar.control(MahjongHudToolbarLayout.VISIBILITY)))
        addRenderableWidget(hideControlsButtonWidget(toolbar.control(MahjongHudToolbarLayout.HIDE_CONTROLS)))
    }

    /**
     * 切換編輯平常還是滑鼠模式的 HUD。
     *
     * @param area 控制項範圍。
     * @return 切換頁面的按鈕。
     */
    private fun pageSelectorButton(area: MahjongHudToolbarLayout.Area): Button {
        val button = RestartableMarqueeButtonWidget.builder(Component.translatable(model.page.translationKey)) {
            model = model.selectPage(CycleButtonInput.next(options = HudLayoutPage.entries, current = model.page))
            rebuildWidgets()
        }.pressesOnSecondaryClick().dimensions(area.x, area.y, area.width, area.height).build()
        toolbarTooltips[button] = selectionTooltip(
            description = Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SELECTOR_PAGE_DESCRIPTION),
            options = HudLayoutPage.entries.map { Component.translatable(it.translationKey) to (it == model.page) },
        )
        return button
    }

    /**
     * 目前編輯的 HUD 選擇器，點擊展開全部 HUD 的清單。
     *
     * @param area 控制項範圍。
     * @return 選擇器按鈕。
     */
    private fun hudSelectorButton(area: MahjongHudToolbarLayout.Area): Button {
        lateinit var button: RestartableMarqueeButtonWidget
        button = RestartableMarqueeButtonWidget.builder(Component.translatable(model.selectedElement.translationKey)) {
            val entries = model.page.elements
            dropdown.toggle(
                key = HUD_SELECTOR_KEY,
                anchor = button,
                options = entries.map { DropdownOption(label = Component.translatable(it.translationKey)) },
                selectedIndex = entries.indexOf(model.selectedElement),
            ) { index ->
                model = model.selectElement(entries[index])
                rebuildWidgets()
            }
        }.dimensions(area.x, area.y, area.width, area.height).build()
        button.selectorExpanded = { dropdown.isOpenFor(HUD_SELECTOR_KEY) }
        toolbarTooltips[button] = ControlTooltip.optionLines(
            description = Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SELECTOR_HUD_DESCRIPTION),
            options = model.page.elements.map { ControlTooltip.Option(label = Component.translatable(it.translationKey), current = it == model.selectedElement) },
        )
        return button
    }

    /**
     * 操作面板的代表性內容情境選擇器，點擊展開全部情境的清單。編輯其他 HUD 時停用，提示框說明沒有情境可切換。
     *
     * @param area 控制項範圍。
     * @return 情境選擇器按鈕。
     */
    private fun scenarioSelectorButton(area: MahjongHudToolbarLayout.Area): Button {
        val entries = previewRenderer.scenarios
        lateinit var button: RestartableMarqueeButtonWidget
        button = RestartableMarqueeButtonWidget.builder(previewRenderer.scenarioLabel(model.scenario)) {
            dropdown.toggle(
                key = SCENARIO_SELECTOR_KEY,
                anchor = button,
                options = entries.map { DropdownOption(label = previewRenderer.scenarioLabel(it)) },
                selectedIndex = entries.indexOf(model.scenario).takeIf { it >= 0 },
            ) { index ->
                model = model.selectScenario(entries[index])
                rebuildWidgets()
            }
        }.dimensions(area.x, area.y, area.width, area.height).build()
        button.selectorExpanded = { dropdown.isOpenFor(SCENARIO_SELECTOR_KEY) }
        val description = Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SELECTOR_SCENARIO_DESCRIPTION)
        button.active = model.selectedElement.hasScenarios
        toolbarTooltips[button] = if (button.active) {
            ControlTooltip.optionLines(
                description = description,
                options = entries.map { ControlTooltip.Option(label = previewRenderer.scenarioLabel(it), current = it == model.scenario) },
            )
        } else {
            listOf(
                description.copy().withStyle(ChatFormatting.GRAY),
                Component.empty(),
                Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SELECTOR_SCENARIO_UNAVAILABLE, Component.translatable(model.selectedElement.translationKey)).withStyle(ChatFormatting.RED),
            )
        }
        return button
    }

    /**
     * 循環切換非作用中 HUD 的預覽方式。與目前編輯哪個 HUD 無關，屬於全域設定。
     *
     * @param area 控制項範圍。
     * @return 切換其他 HUD 預覽方式的按鈕。
     */
    private fun visibilitySelectorButton(area: MahjongHudToolbarLayout.Area): Button {
        val button = RestartableMarqueeButtonWidget.builder(Component.translatable(model.otherHudVisibility.translationKey)) {
            val entries = HudPreviewVisibility.entries
            model = model.selectVisibility(CycleButtonInput.next(options = entries, current = model.otherHudVisibility))
            rebuildWidgets()
        }.pressesOnSecondaryClick().dimensions(area.x, area.y, area.width, area.height).build()
        val description = Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SELECTOR_VISIBILITY_DESCRIPTION)
        button.active = model.page == HudLayoutPage.STANDARD
        toolbarTooltips[button] = if (button.active) {
            selectionTooltip(
                description = description,
                options = HudPreviewVisibility.entries.map { Component.translatable(it.translationKey) to (it == model.otherHudVisibility) },
            )
        } else {
            listOf(
                description.copy().withStyle(ChatFormatting.GRAY),
                Component.empty(),
                Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SELECTOR_VISIBILITY_UNAVAILABLE).withStyle(ChatFormatting.RED),
            )
        }
        return button
    }

    /**
     * 全域的隱藏控制項按鈕。與目前編輯哪個 HUD 無關。
     *
     * @param area 控制項範圍。
     * @return 點擊後隱藏編輯控制項的按鈕。
     */
    private fun hideControlsButtonWidget(area: MahjongHudToolbarLayout.Area): Button = RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_HIDE_CONTROLS)) {
        model = model.withControlsHidden(true)
        updateControlVisibility()
    }.dimensions(area.x, area.y, area.width, area.height).build()

    /**
     * 建立循環切換按鈕的提示（每個元素一行）：說明、全部選項與目前選項，以及操作提示。
     *
     * @param description 控制項說明。
     * @param options 選項名稱與是否選取。
     * @return 提示框的每一行。
     */
    private fun selectionTooltip(description: Component, options: List<Pair<Component, Boolean>>): List<Component> = ControlTooltip.optionLines(
        description = description,
        options = options.map { (label, selected) -> ControlTooltip.Option(label = label, current = selected) },
        hints = CycleButtonInput.hintTexts(optionCount = options.size),
    )

    /** Esc 使用與返回按鈕相同的未保存變更保護。 */
    override fun onClose() {
        if (model.controlsManuallyHidden) {
            model = model.withControlsHidden(false)
            updateControlVisibility()
        } else {
            requestReturn()
        }
    }

    /** 繪製背景、參考線與全部可拖曳的 HUD 預覽。 */
    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        measurePreviews()
        val showsTable = model.page == HudLayoutPage.MOUSE_MODE
        if (showsTable) renderDemoTable(context) else context.fill(0, 0, width, height, SCREEN_OVERLAY_COLOR)
        context.fill(width / 2, 24, width / 2 + 1, height - 34, GUIDE_COLOR)
        context.fill(0, height / 2, width, height / 2 + 1, GUIDE_COLOR)
        model.page.elements.forEach { element ->
            if (showsTable) {
                renderMouseModePreview(context, element, mouseX, mouseY)
            } else if (element == model.selectedElement) {
                renderPreview(context, element, bounds(element), mouseX, mouseY)
            } else {
                when (model.otherHudVisibility) {
                    HudPreviewVisibility.OUTLINE -> renderOutline(context, element, bounds(element))
                    HudPreviewVisibility.HIDDEN -> Unit
                }
            }
        }
        applyFailureKey?.let { key -> renderApplyFailure(context, key, mouseX, mouseY) }
        if (!showsTable) context.drawCenteredString(font, title, width / 2, TITLE_Y, TITLE_COLOR)
        if (model.controlsVisible) {
            context.layer(EDITOR_CONTROLS_Z) {
                if (showsTable) {
                    renderTextPlate(context, (width - font.width(title)) / 2, TITLE_Y, font.width(title))
                    context.drawCenteredString(font, title, width / 2, TITLE_Y, TITLE_COLOR)
                }
                renderControls(context, mouseX, mouseY, delta)
            }
        } else if (model.controlsManuallyHidden && model.dragging == null) {
            context.drawCenteredString(
                font = font,
                text = Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SHOW_CONTROLS_HINT),
                centerX = width / 2,
                y = height - 12,
                color = 0xB0B0B0,
            )
        }
        renderTrimmedPreviewTooltip(context, mouseX, mouseY)
    }

    /**
     * 外框預覽太窄而讓名稱被截斷時，補一個完整名稱與位置的 tooltip。選取中的元素已在外框旁標示完整內容，不另外顯示。
     *
     * 只在沒有拖曳、且游標不在任何工具列按鈕上時顯示，避免與按鈕本身的 tooltip 疊在一起。
     *
     * @param context 畫面繪製環境。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     */
    private fun renderTrimmedPreviewTooltip(context: GuiCanvas, mouseX: Int, mouseY: Int) {
        if (model.dragging != null || model.page == HudLayoutPage.MOUSE_MODE) return
        if (model.controlsVisible && toolbarTooltips.keys.any { it.visible && it.isHovered(mouseX, mouseY) }) return
        val element = model.hitTest(
            mouseX = mouseX.toDouble(),
            mouseY = mouseY.toDouble(),
            screenWidth = width,
            screenHeight = height,
        ) ?: return
        if (element == model.selectedElement) return
        val name = Component.translatable(element.translationKey)
        val position = positionText(element)
        if (font.width(name) <= previewTextWidth(bounds(element))) return
        context.renderComponentTooltip(font, listOf(name, Component.literal(position)), mouseX, mouseY)
    }

    /** 左鍵按住任一預覽框時開始拖曳。按鈕點擊完全交由原版流程處理。 */
    override fun mouseButtonPressed(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (dropdown.mouseClicked(font, height, mouseX, mouseY, button)) return true
        if (model.controlsVisible && super.mouseButtonPressed(mouseX, mouseY, button)) return true
        if (button == 0) {
            val element = model.hitTest(
                mouseX = mouseX,
                mouseY = mouseY,
                screenWidth = width,
                screenHeight = height,
            )
            if (element != null) {
                model = model.beginDrag(
                    element = element,
                    mouseX = mouseX,
                    mouseY = mouseY,
                    screenWidth = width,
                    screenHeight = height,
                )
                updateControlVisibility()
                return true
            }
        }
        return false
    }

    /** 依 HUD 可調整軸更新比例，並由比例座標自然限制完整 bounds 在畫面內。 */
    override fun mouseButtonDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        if (dropdown.isOpen) return true
        if (model.dragging == null) return super.mouseButtonDragged(mouseX, mouseY, button, deltaX, deltaY)
        if (button != 0) return false
        model = model.dragTo(
            mouseX = mouseX,
            mouseY = mouseY,
            screenWidth = width,
            screenHeight = height,
        )
        applyFailureKey = null
        refreshButtons()
        return true
    }

    /** 結束HUD 元件的拖曳。 */
    override fun endPointerDrags() {
        model = model.endDrag()
    }

    /** 放開左鍵後結束拖曳。 */
    override fun mouseButtonReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == 0 && model.dragging != null) {
            model = model.endDrag()
            rebuildWidgets()
            return true
        }
        return super.mouseButtonReleased(mouseX, mouseY, button)
    }

    /** HUD 清單展開時在清單內捲動。 */
    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        if (dropdown.mouseScrolled(font, height, amount)) return true
        return super.mouseWheelScrolled(mouseX, mouseY, amount)
    }

    /** HUD 清單展開時由清單處理按鍵，Esc 只收合清單。 */
    override fun keyboardKeyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (dropdown.keyPressed(font, height, keyCode)) return true
        return super.keyboardKeyPressed(keyCode, scanCode, modifiers)
    }

    /**
     * 透過父畫面保存 HUD 配置。
     *
     * @param returnAfterSave 沒有變更或已保存在本機時是否返回父畫面。同步失敗的訊息與重試由父畫面提供。
     */
    private fun apply(returnAfterSave: Boolean) {
        if (!model.hasUnsavedChanges) {
            if (returnAfterSave) gameClient?.setScreen(parent)
            return
        }
        val result = parent.applyHudLayout(model.draft)
        applyFailureKey = result.failureKey
        if (result.saved) {
            model = model.markApplied()
            refreshButtons()
            if (returnAfterSave) gameClient?.setScreen(parent)
        }
    }

    /**
     * 在底部按鈕列上方繪製套用失敗訊息。放不下時截斷，游標停在上面時以跑馬燈顯示全文。
     *
     * @param context 畫面繪製情境。
     * @param key 失敗訊息的翻譯鍵。
     * @param mouseX 游標的水平座標。
     * @param mouseY 游標的垂直座標。
     */
    private fun renderApplyFailure(context: GuiCanvas, key: String, mouseX: Int, mouseY: Int) {
        val y = toolbar.footerTop - APPLY_FAILURE_GAP
        val hovered = mouseX in APPLY_FAILURE_MARGIN until width - APPLY_FAILURE_MARGIN && mouseY in y until y + font.lineHeight
        MarqueeText.draw(
            context = context,
            textRenderer = font,
            text = Component.translatable(key),
            left = APPLY_FAILURE_MARGIN,
            width = width - 2 * APPLY_FAILURE_MARGIN,
            y = y,
            color = ScreenRendering.ERROR_TEXT_COLOR,
            state = applyFailureMarquee,
            subject = key.takeIf { hovered },
            centered = true,
        )
    }

    /** 無變更時直接返回。有變更時開啟三選項確認畫面。 */
    private fun requestReturn() {
        if (!model.hasUnsavedChanges) {
            gameClient?.setScreen(parent)
        } else {
            gameClient?.setScreen(
                UnsavedChangesConfirmationScreen(
                    previousScreen = this,
                    onApply = {
                        gameClient?.setScreen(this)
                        apply(returnAfterSave = true)
                    },
                    onDiscard = { gameClient?.setScreen(parent) },
                    changesPreview = clientConfigDifferenceText(
                        from = MahjongClientConfigState(hudLayout = model.baseline),
                        to = MahjongClientConfigState(hudLayout = model.draft),
                    ),
                ),
            )
        }
    }

    /** 依目前草稿更新按鈕狀態與差異 tooltip。 */
    private fun refreshButtons() {
        val tooltip = if (!model.hasUnsavedChanges) {
            null
        } else {
            Tooltip.create(
                clientConfigDifferenceText(
                    from = MahjongClientConfigState(hudLayout = model.baseline),
                    to = MahjongClientConfigState(hudLayout = model.draft),
                ),
            )
        }
        applyButton?.active = model.hasUnsavedChanges
        undoButton?.active = model.hasUnsavedChanges
        resetButton?.active = !model.isDefault
        applyButton?.setTooltip(tooltip)
        undoButton?.setTooltip(tooltip)
    }

    /** 依手動隱藏、拖曳狀態與目前焦點同步全部原版 widget 的顯示狀態。 */
    private fun updateControlVisibility() {
        val visible = model.controlsVisible
        if (!visible) dropdown.close()
        children().filterIsInstance<Button>().forEach { it.visible = visible }
    }

    /**
     * 繪製控制項上方的標籤、全部按鈕的不透明底色與本體，以及展開的 HUD 清單。按鈕的 tooltip 延後到最後才畫，
     * 確保不會被之後繪製的按鈕蓋住。HUD 清單展開時不顯示 tooltip。
     *
     * @param context 畫面繪製環境。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param delta 本次繪製使用的 tick 內插比例。
     */
    private fun renderControls(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        listOf(
            MahjongHudToolbarLayout.PAGE to MinecraftClientConfigScreenKeys.HUD_LAYOUT_SELECTOR_PAGE,
            MahjongHudToolbarLayout.HUD to MinecraftClientConfigScreenKeys.HUD_LAYOUT_SELECTOR_HUD,
            MahjongHudToolbarLayout.SCENARIO to MinecraftClientConfigScreenKeys.HUD_LAYOUT_SELECTOR_SCENARIO,
            MahjongHudToolbarLayout.VISIBILITY to MinecraftClientConfigScreenKeys.HUD_LAYOUT_SELECTOR_VISIBILITY,
        ).forEach { (index, key) ->
            val area = toolbar.control(index)
            val enabled = when (index) {
                MahjongHudToolbarLayout.SCENARIO -> scenarioButton?.active == true
                MahjongHudToolbarLayout.VISIBILITY -> visibilityButton?.active == true
                else -> true
            }
            val caption = fitClientText(text = Component.translatable(key).string, maximumWidth = area.width, width = font::width)
            if (model.page == HudLayoutPage.MOUSE_MODE) renderTextPlate(context, area.x, toolbar.captionY(index), font.width(caption))
            context.drawString(font, Component.literal(caption), area.x, toolbar.captionY(index), if (enabled) CAPTION_COLOR else DISABLED_CAPTION_COLOR)
        }
        children().filterIsInstance<Button>().filter { it.visible }.forEach { button ->
            context.fill(button.x, button.y, button.x + button.width, button.y + button.height, EDITOR_BUTTON_BACKING_COLOR)
        }
        renderWidgets(context, dropdown.pointer(mouseX), dropdown.pointer(mouseY), delta)
        if (!dropdown.isOpen) {
            toolbarTooltips.entries.firstOrNull { (button, _) -> button.visible && button.isHovered(mouseX, mouseY) }
                ?.let { (_, tooltip) -> context.renderComponentTooltip(font, tooltip, mouseX, mouseY) }
        }
        dropdown.render(context, font, height, mouseX, mouseY)
    }

    /**
     * 在示範牌桌上的文字後面畫深色底，不和後面的 HUD 混在一起。
     *
     * @param context 畫面繪製環境。
     * @param left 文字左界。
     * @param top 文字上界。
     * @param textWidth 文字寬度。
     */
    private fun renderTextPlate(context: GuiCanvas, left: Int, top: Int, textWidth: Int) = context.fill(
        left = left - PREVIEW_LABEL_PADDING,
        top = top - PREVIEW_LABEL_PADDING,
        right = left + textWidth + PREVIEW_LABEL_PADDING,
        bottom = top + font.lineHeight,
        color = EDITOR_BUTTON_BACKING_COLOR,
    )

    /**
     * 判斷游標是否在按鈕範圍內。停用的按鈕也算，讓停用原因的提示框可以顯示。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 游標在按鈕範圍內時為 true。
     */
    private fun Button.isHovered(mouseX: Int, mouseY: Int): Boolean = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height

    /** 以範例內容量測每個 HUD 的實際尺寸，讓預覽框與實際 HUD 同寬同高。無法量測的 HUD 沿用模型的內建預設尺寸。 */
    private fun measurePreviews() {
        model.page.elements.forEach { element ->
            val size = previewRenderer.size(
                element = element,
                scenario = model.scenario,
                automaticControlLabels = automaticControlLabels,
                screenWidth = width,
                screenHeight = height,
                panelScale = MouseModePanelScale.current(width, height),
            ) ?: return@forEach
            if (model.measuredSizes[element] != size) model = model.withMeasuredSize(element, size)
        }
    }

    /**
     * 預覽框內可用於文字的寬度，左右各留一點內距。
     *
     * @param bounds 預覽框邊界。
     * @return 扣除左右內距的文字寬度，至少為一像素。
     */
    private fun previewTextWidth(bounds: MahjongHudBounds): Int = (bounds.width - PREVIEW_TEXT_PADDING * 2).coerceAtLeast(1)

    /**
     * 依可用寬度截斷預覽框內的文字。
     *
     * @param text 原始文字。
     * @param maxWidth 可用的像素寬度。
     * @return 適合預覽框寬度的純文字。
     */
    private fun trimToPreview(text: Component, maxWidth: Int): Component = Component.literal(
        fitClientText(
            text = text.string,
            maximumWidth = maxWidth,
            width = font::width,
        ),
    )

    /**
     * 預覽框內顯示的位置百分比。只可調整垂直位置的元素不顯示 X。
     *
     * @param element 欲顯示位置的 HUD 元件。
     * @return 可調整軸的位置百分比文字。
     */
    private fun positionText(element: HudElement): String {
        val vertical = "Y ${percent(model.verticalRatio(element))}%"
        return if (element.adjustsHorizontally) "X ${percent(model.horizontalRatio(element))}%  $vertical" else vertical
    }

    /**
     * 將比例轉為整數百分比。
     *
     * @param value 位置比例。
     * @return 四捨五入後的整數百分比。
     */
    private fun percent(value: Double): Int = (value * 100).roundToInt()

    /**
     * 取得一個預覽框目前的完整 bounds。
     *
     * @param element 欲查詢的 HUD 元件。
     * @return 依目前草稿、畫面尺寸與量測值計算的邊界。
     */
    private fun bounds(element: HudElement): MahjongHudBounds = model.bounds(
        element = element,
        screenWidth = width,
        screenHeight = height,
    )

    /**
     * 畫出示範牌桌，並計算滑鼠模式各個 HUD 在這張牌桌上的範圍。
     *
     * @param context 畫面繪製環境。
     */
    private fun renderDemoTable(context: GuiCanvas) {
        val window = Minecraft.getInstance().window
        val view = demoTable.view(mouseMode, aspect = window.width.coerceAtLeast(1).toDouble() / window.height.coerceAtLeast(1))
        sceneRenderer.render(context, view.scene, view.shot)
        val hand = MouseModeHandArea.of(view.hand, width, height)
        val layout = MouseModeHudLayout(width, height, model.draft.mouseMode)
        val actions = previewRenderer.mouseModeActions(model.scenario, layout, hand)
        mouseModeActions = actions
        val areas = MouseModeHudAreas.of(
            layout = layout,
            hand = hand,
            shown = emptyMap(),
            sizeOf = { element ->
                model.previewSize(HudElement.entries.first { it.mouseModeElement == element }, width, height).let { it.width to it.height }
            },
            actions = actions,
        )
        model = model.withMouseModeBounds(
            bounds = model.page.elements.mapNotNull { element -> element.mouseModeElement?.let { element to areas.getValue(it).toBounds() } }.toMap(),
            buttons = (actions.buttons + listOfNotNull(actions.skip)).fold(actions.row, ScreenRectangle::enclosing).toBounds(),
        )
    }

    /** 換成編輯器使用的範圍。 */
    private fun ScreenRectangle.toBounds(): MahjongHudBounds = MahjongHudBounds(left = left(), top = top(), width = width(), height = height())

    /**
     * 在示範牌桌上畫出滑鼠模式的一個 HUD。選取中或游標指著的標示名稱與位置。
     *
     * @param context 畫面繪製環境。
     * @param element 欲繪製的 HUD 元件。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     */
    private fun renderMouseModePreview(context: GuiCanvas, element: HudElement, mouseX: Int, mouseY: Int) {
        val area = bounds(element)
        previewRenderer.renderMouseModeAt(
            context = context,
            element = element.mouseModeElement ?: return,
            scenario = model.scenario,
            area = ScreenRectangle(area.left, area.top, area.width, area.height),
            automaticControlLabels = automaticControlLabels,
            opacity = 1f,
            actions = mouseModeActions,
            panelScale = MouseModePanelScale.current(width, height),
        )
        val visible = model.visibleBounds(element, width, height)
        val pointed = model.dragging ?: model.hitTest(mouseX.toDouble(), mouseY.toDouble(), width, height)
        val highlighted = element == model.selectedElement || element == pointed
        context.renderOutline(visible.left, visible.top, visible.width, visible.height, if (highlighted) SELECTED_BORDER_COLOR else TABLE_OUTLINE_COLOR)
        if (highlighted) renderPreviewLabel(context, element, visible, hovered = element == pointed)
    }

    /**
     * 繪製與正式 HUD 視覺語言一致的拖曳預覽。
     *
     * @param context 畫面繪製環境。
     * @param element 欲繪製的 HUD 元件。
     * @param bounds 預覽框邊界。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     */
    private fun renderPreview(
        context: GuiCanvas,
        element: HudElement,
        bounds: MahjongHudBounds,
        mouseX: Int,
        mouseY: Int,
    ) {
        val hovered = bounds.contains(mouseX.toDouble(), mouseY.toDouble())
        previewRenderer.render(
            context = context,
            element = element,
            scenario = model.scenario,
            layout = model.draft,
            automaticControlLabels = automaticControlLabels,
            opacity = if (hovered || model.dragging == element) PREVIEW_HOVER_OPACITY else PREVIEW_OPACITY,
        )
        context.renderOutline(bounds.left, bounds.top, bounds.width, bounds.height, SELECTED_BORDER_COLOR)
        renderPreviewLabel(context, element, bounds, hovered)
    }

    /**
     * 在預覽外框上方標示名稱與位置。上方空間不足時改標在下方。
     *
     * @param context 畫面繪製環境。
     * @param element 欲標示的 HUD 元件。
     * @param bounds 預覽框邊界。
     * @param hovered 游標是否位於預覽框內，影響文字顏色。
     */
    private fun renderPreviewLabel(context: GuiCanvas, element: HudElement, bounds: MahjongHudBounds, hovered: Boolean) {
        val label = Component.translatable(element.translationKey).append("  ").append(positionText(element))
        val labelWidth = (font.width(label) + PREVIEW_LABEL_PADDING * 2).coerceAtMost(width)
        val labelHeight = font.lineHeight + PREVIEW_LABEL_PADDING * 2
        val left = (bounds.left + bounds.width / 2 - labelWidth / 2).coerceIn(0, (width - labelWidth).coerceAtLeast(0))
        val above = bounds.top - PREVIEW_LABEL_GAP - labelHeight
        val top = (if (above >= 0) above else bounds.bottom + PREVIEW_LABEL_GAP).coerceIn(0, (height - labelHeight).coerceAtLeast(0))
        context.fill(left, top, left + labelWidth, top + labelHeight, PREVIEW_LABEL_BACKGROUND)
        context.drawCenteredString(
            font = font,
            text = label,
            centerX = left + labelWidth / 2,
            y = top + PREVIEW_LABEL_PADDING,
            color = if (hovered) TITLE_COLOR else 0xFFFFFF,
        )
    }

    /**
     * 以淡暗背景、外框與置中名稱表示非作用中的 HUD。
     *
     * @param context 畫面繪製環境。
     * @param element 欲繪製的 HUD 元件。
     * @param bounds 預覽框邊界。
     */
    private fun renderOutline(context: GuiCanvas, element: HudElement, bounds: MahjongHudBounds) {
        context.fill(bounds.left, bounds.top, bounds.right, bounds.bottom, OUTLINE_BACKGROUND_COLOR)
        context.renderOutline(bounds.left, bounds.top, bounds.width, bounds.height, OUTLINE_COLOR)
        val label = trimToPreview(Component.translatable(element.translationKey), previewTextWidth(bounds))
        context.drawCenteredString(font, label, bounds.left + bounds.width / 2, bounds.top + 7, OUTLINE_TEXT_COLOR)
    }

    /** Editor 配色與 Z 位移常數。工具列版位常數見 [MahjongHudToolbarLayout]。 */
    private companion object {
        /** HUD 選擇器展開清單的識別值。 */
        const val HUD_SELECTOR_KEY = "hud"

        /** 預覽情境選擇器展開清單的識別值。 */
        const val SCENARIO_SELECTOR_KEY = "scenario"

        /** 套用失敗訊息與底部按鈕列之間的距離。 */
        const val APPLY_FAILURE_GAP = 12

        /** 套用失敗訊息與畫面左右邊緣之間的最小距離。 */
        const val APPLY_FAILURE_MARGIN = 8

        /** 工具列標籤的文字顏色。 */
        const val CAPTION_COLOR = 0xBBBBBB

        /** 停用控制項的標籤文字顏色。 */
        const val DISABLED_CAPTION_COLOR = 0x777777

        /** 預覽框內文字與左右邊界之間的內距。 */
        const val PREVIEW_TEXT_PADDING = 2

        /** 全畫面半透明遮罩。 */
        const val SCREEN_OVERLAY_COLOR = 0x88000000.toInt()

        /** 選取中 HUD 的真實內容預覽不透明度。 */
        const val PREVIEW_OPACITY = 0.6f

        /** 游標停在預覽上或正在拖曳時的不透明度。 */
        const val PREVIEW_HOVER_OPACITY = 0.85f

        /** 預覽標籤背景。 */
        const val PREVIEW_LABEL_BACKGROUND = 0xCC101820.toInt()

        /** 預覽標籤文字與背景邊緣的內距。 */
        const val PREVIEW_LABEL_PADDING = 2

        /** 預覽標籤與外框之間的間距。 */
        const val PREVIEW_LABEL_GAP = 2

        /** 僅外框預覽仍保留的極淡背景。 */
        const val OUTLINE_BACKGROUND_COLOR = 0x30202B35

        /** 目前選取 HUD 的強調外框色。 */
        const val SELECTED_BORDER_COLOR = 0xFFE2B84B.toInt()

        /** 示範牌桌上沒有選取的 HUD 外框色。 */
        const val TABLE_OUTLINE_COLOR = 0xFF8796A3.toInt()

        /** 非作用中 HUD 外框色。 */
        const val OUTLINE_COLOR = 0x668796A3

        /** 非作用中 HUD 名稱的低對比文字色。 */
        const val OUTLINE_TEXT_COLOR = 0x668796A3

        /** 僅位於每顆 editor 按鈕自身範圍內的不透明底色。 */
        const val EDITOR_BUTTON_BACKING_COLOR = 0xFF101820.toInt()

        /** Editor 控制項高於不同 GUI render layer 中 HUD 文字的 Z 位移。 */
        const val EDITOR_CONTROLS_Z = 400f

        /** 中心參考線。 */
        const val GUIDE_COLOR = 0x446A7C8C

        /** 標題的上界。 */
        const val TITLE_Y = 10

        /** 標題與 hover 強調色。 */
        const val TITLE_COLOR = 0xFFD54F
    }
}
