package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ControlTooltip
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOverlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.SettingsFooterButtons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.UnsavedChangesConfirmationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.PixelScrollState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.MarqueeState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeDraft
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.showSystemToast
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.MinecraftThemeScreenKeys
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.client.gui.screens.packs.PackSelectionScreen
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentUtils
import net.minecraft.util.FormattedCharSequence
import org.lwjgl.glfw.GLFW

/**
 * 選擇主題的畫面，從客戶端設定開啟。內容由上往下分段排列，放不下時捲動。
 *
 * - 選擇後按套用或完成才更換，因為會重新載入資源包。這時兩個按鈕的文字變成黃色。
 * - 更換失敗時在底部顯示原因，並另外顯示通知，因為這個畫面可能已經關閉。
 *
 * @property parent 返回時顯示的畫面。
 * @param switcher 讀取與更換主題。
 */
internal class ThemeScreen(
    private val parent: Screen?,
    switcher: ThemeSwitcher,
) : MahjongScreen(Component.translatable(MinecraftThemeScreenKeys.TITLE)) {
    /** 尚未套用的主題。 */
    private val theme = ThemeDraft(switcher)

    /** 最近一次更換主題失敗的結果。 */
    private var failure: ThemeSwitchResult? = null

    /** 上一個 client tick 是否正在載入資源。 */
    private var reloading = false

    /** 下一個 client tick 是否需要重建元件。 */
    private var rebuildRequested = false

    /** 選擇器展開的清單。 */
    private val dropdown = DropdownOverlay()

    /** 底部狀態文字的跑馬燈進度。 */
    private val statusMarquee = MarqueeState()

    /** 目前的畫面版面。 */
    private lateinit var layout: ThemeScreenLayout

    /** 內容捲動與捲軸拖曳。 */
    private val scroll = PixelScrollState()

    /** 隨內容捲動的按鈕，以及它們在內容座標中的上界。 */
    private val contentButtons = mutableListOf<Pair<RestartableMarqueeButtonWidget, Int>>()

    /** 恢復預設值按鈕。 */
    private var resetButton: Button? = null

    /** 復原按鈕。 */
    private var undoButton: Button? = null

    /** 套用按鈕。 */
    private var applyButton: Button? = null

    /** 完成按鈕。 */
    private var doneButton: Button? = null

    /** 每次顯示這個畫面時重新讀取目前的主題，因為玩家可能剛在資源包頁面改過。 */
    override fun added() {
        super.added()
        theme.read()
    }

    override fun init() {
        dropdown.close()
        theme.load()
        layout = layout()
        scroll.relayout(layout = layout, contentHeight = layout.totalHeight)
        contentButtons.clear()
        addSelector()
        addContentButton(
            button = RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftThemeScreenKeys.OPEN_RESOURCE_PACKS)) { openResourcePacks() }
                .dimensions(layout.frame.contentLeft, layout.contentTop + layout.packButtonY, layout.packButtonWidth, FormScreenLayout.BUTTON_HEIGHT)
                .build(),
            y = layout.packButtonY,
        )
        addFooter()
        refreshButtons()
    }

    /**
     * 加入隨內容捲動的按鈕。按鈕只在內容區內可點，由畫面在內容裁切內繪製。
     *
     * @param button 按鈕。
     * @param y 內容座標中的上界。
     */
    private fun addContentButton(button: RestartableMarqueeButtonWidget, y: Int) {
        button.clickClip = { mouseX, mouseY -> layout.inContent(mouseX, mouseY) }
        addWidget(button)
        contentButtons += button to y
    }

    /** 建立展開主題清單的選擇器。 */
    private fun addSelector() {
        val choices = listOf(null) + theme.themes
        val selected = choices.indexOfFirst { it?.id == theme.chosen?.id }.coerceAtLeast(0)
        lateinit var selector: RestartableMarqueeButtonWidget
        selector = RestartableMarqueeButtonWidget.builder(themeName(choices[selected])) {
            dropdown.toggle(
                key = DROPDOWN_KEY,
                anchor = selector,
                options = choices.map { DropdownOption(label = themeName(it), description = it?.incompatibility) },
                selectedIndex = selected,
            ) { index -> choose(choices[index]) }
        }
            .dimensions(layout.selectorLeft, layout.contentTop + layout.selectorY, layout.selectorWidth, FormScreenLayout.BUTTON_HEIGHT)
            .build()
        selector.selectorExpanded = { dropdown.isOpenFor(DROPDOWN_KEY) }
        selector.tooltip = Tooltip.create(
            ControlTooltip.options(
                description = Component.translatable(MinecraftThemeScreenKeys.CHOOSE_DESCRIPTION),
                options = choices.mapIndexed { index, choice -> ControlTooltip.Option(label = themeName(choice), current = index == selected) },
                notice = choices[selected]?.incompatibility,
            ),
        )
        addContentButton(selector, layout.selectorY)
    }

    /** 建立恢復預設值、復原、套用與完成。 */
    private fun addFooter() {
        val footer = layout.frame.footer(SettingsFooterButtons.COUNT)

        /**
         * 建立底部按鈕。
         *
         * @param index 按鈕在底部操作列中的順序。
         * @param key 按鈕文字的翻譯鍵。
         * @param action 點擊時執行的動作。
         * @return 已加入畫面的按鈕。
         */
        fun button(index: Int, key: String, action: () -> Unit): Button = addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(key)) { action() }
                .dimensions(footer.buttonX(index), layout.frame.footerY, footer.buttonWidth(index), FormScreenLayout.BUTTON_HEIGHT)
                .build(),
        )
        resetButton = button(SettingsFooterButtons.RESET, MinecraftClientConfigScreenKeys.RESET_DEFAULTS) { choose(null) }
        undoButton = button(SettingsFooterButtons.UNDO, MinecraftClientConfigScreenKeys.UNDO) { choose(theme.active) }
        applyButton = button(SettingsFooterButtons.APPLY, MinecraftClientConfigScreenKeys.APPLY) { apply(closeAfterStart = false) }
        doneButton = button(SettingsFooterButtons.DONE, MinecraftClientConfigScreenKeys.DONE) { apply(closeAfterStart = true) }
    }

    /** 資源載入完成後重新讀取主題，並處理延後的重建。 */
    override fun tick() {
        super.tick()
        val reloadingNow = minecraft?.overlay != null
        if (reloading && !reloadingNow) {
            theme.read()
            rebuildRequested = true
        }
        reloading = reloadingNow
        if (rebuildRequested) {
            rebuildRequested = false
            rebuildWidgets()
        }
    }

    override fun render(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        renderScreenBackground(context, mouseX, mouseY, delta)
        renderContentBackground(context)
        ScreenRendering.title(context, font, title, width)
        renderContent(context, dropdown.pointer(mouseX), dropdown.pointer(mouseY), delta)
        val bar = layout.scrollbar(contentHeight = layout.totalHeight, scroll = scroll.offset)
        if (bar.maximumScroll > 0) {
            val left = layout.frame.scrollbarLeft
            VerticalScrollbar.renderWithin(context, left, left + VerticalScrollbar.WIDTH, bar)
        }
        failure?.messageKey?.let { key ->
            ScreenRendering.status(
                context = context,
                textRenderer = font,
                layout = layout.frame,
                message = Component.translatable(key),
                color = ScreenRendering.ERROR_TEXT_COLOR,
                marquee = statusMarquee,
                mouseX = mouseX,
                mouseY = mouseY,
            )
        }
        renderWidgets(context, dropdown.pointer(mouseX), dropdown.pointer(mouseY), delta)
        dropdown.render(context, font, height, mouseX, mouseY)
    }

    /**
     * 在內容區裁切內繪製各段文字與按鈕。
     *
     * @param context 畫面繪製環境。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param delta 畫面更新比例。
     */
    private fun renderContent(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        val frame = layout.frame
        context.enableScissor(frame.contentLeft, layout.contentTop, frame.contentRight, layout.contentBottom)
        renderText(context, Component.translatable(MinecraftThemeScreenKeys.CHOOSE), ThemeScreenLayout.HEADING_Y, ScreenRendering.HEADING_TEXT_COLOR)
        renderText(context, Component.translatable(MinecraftThemeScreenKeys.CHOOSE_DESCRIPTION), layout.descriptionY, ScreenRendering.TEXT_COLOR)
        coveredText()?.let { renderText(context, it, layout.warningY, ScreenRendering.WARNING_TEXT_COLOR, centered = true) }
        renderText(context, Component.translatable(MinecraftThemeScreenKeys.OTHER_PACKS), layout.packHeadingY, ScreenRendering.HEADING_TEXT_COLOR)
        renderText(context, Component.translatable(MinecraftThemeScreenKeys.OTHER_PACKS_DESCRIPTION), layout.packDescriptionY, ScreenRendering.TEXT_COLOR)
        val inside = layout.inContent(mouseX.toDouble(), mouseY.toDouble()) && !scroll.isDragging
        contentButtons.forEach { (button, y) ->
            button.y = layout.contentTop + y - scroll.offset.toInt()
            button.visible = button.y < layout.contentBottom && button.y + button.height > layout.contentTop
            button.render(context, if (inside) mouseX else OUTSIDE, if (inside) mouseY else OUTSIDE, delta)
        }
        context.disableScissor()
    }

    /**
     * 繪製一段自動換行的文字。
     *
     * @param context 畫面繪製環境。
     * @param text 文字。
     * @param y 內容座標中的上界。
     * @param color 文字顏色。
     * @param centered 每一行是否水平置中。
     */
    private fun renderText(context: GuiGraphics, text: Component, y: Int, color: Int, centered: Boolean = false) {
        val frame = layout.frame
        val top = layout.contentTop + y - scroll.offset.toInt()
        font.split(text, frame.contentWidth).forEachIndexed { index, line ->
            val x = if (centered) frame.contentLeft + (frame.contentWidth - font.width(line)) / 2 else frame.contentLeft
            context.drawString(font, line, x, top + index * ThemeScreenLayout.LINE_HEIGHT, color)
        }
    }

    /** 下拉清單展開時不讓底層元件排入提示框。 */
    override fun setTooltipForNextRenderPass(lines: List<FormattedCharSequence>, positioner: ClientTooltipPositioner, focused: Boolean) {
        if (!dropdown.isOpen) super.setTooltipForNextRenderPass(lines, positioner, focused)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (dropdown.mouseClicked(font, height, mouseX, mouseY, button)) return true
        val pressed = button == GLFW.GLFW_MOUSE_BUTTON_LEFT &&
            layout.frame.isOverScrollbar(mouseX, mouseY) &&
            scroll.press(mouseY = mouseY, layout = layout, contentHeight = layout.totalHeight)
        return pressed || super.mouseClicked(mouseX, mouseY, button)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        val dragged = button == GLFW.GLFW_MOUSE_BUTTON_LEFT && scroll.drag(mouseY = mouseY, layout = layout, contentHeight = layout.totalHeight)
        return dragged || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val released = button == GLFW.GLFW_MOUSE_BUTTON_LEFT && scroll.release()
        return released || super.mouseReleased(mouseX, mouseY, button)
    }

    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        if (dropdown.mouseScrolled(font, height, amount)) return true
        if (!layout.inContent(mouseX, mouseY)) return super.mouseWheelScrolled(mouseX, mouseY, amount)
        scroll.scrollBy(amount = amount, layout = layout, contentHeight = layout.totalHeight)
        return true
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean = dropdown.keyPressed(font, height, keyCode) || super.keyPressed(keyCode, scanCode, modifiers)

    /** 主題畫面不暫停遊戲。 */
    override fun isPauseScreen(): Boolean = false

    /** 沒有變更時返回上層畫面。有尚未套用的選擇時先詢問。 */
    override fun onClose() {
        if (!theme.isChanged) {
            minecraft?.setScreen(parent)
            return
        }
        minecraft?.setScreen(
            UnsavedChangesConfirmationScreen(
                previousScreen = this,
                onApply = {
                    minecraft?.setScreen(this)
                    apply(closeAfterStart = true)
                },
                onDiscard = { minecraft?.setScreen(parent) },
                changesPreview = changes(),
            ),
        )
    }

    /**
     * 選擇主題，不立即套用。
     *
     * @param choice 主題。null 表示預設外觀。
     */
    private fun choose(choice: ThemePack?) {
        theme.choose(choice)
        failure = null
        rebuildRequested = true
    }

    /**
     * 開始更換主題。重新載入資源後才知道結果。
     *
     * @param closeAfterStart 開始更換後是否返回上層畫面。無法開始時留在這個畫面。
     */
    private fun apply(closeAfterStart: Boolean) {
        if (theme.isChanged) {
            failure = null
            val accepted = theme.apply(::onFinished)
            if (!accepted || failure != null) return
        }
        if (closeAfterStart) minecraft?.setScreen(parent) else refreshButtons()
    }

    /**
     * 記錄更換的結果，失敗時顯示通知。
     *
     * @param result 更換的結果。
     */
    private fun onFinished(result: ThemeSwitchResult) {
        rebuildRequested = true
        val key = result.messageKey ?: return
        failure = result
        showSystemToast(
            client = Minecraft.getInstance(),
            title = Component.translatable(MinecraftThemeScreenKeys.FAILED),
            message = Component.translatable(key),
        )
    }

    /** 依目前的選擇更新底部按鈕。 */
    private fun refreshButtons() {
        val changed = theme.isChanged
        val idle = !theme.isSwitching
        resetButton?.active = idle && theme.chosen != null
        undoButton?.active = idle && changed
        applyButton?.active = idle && changed
        val changes = if (changed) changes() else null
        val applied = changes?.copy()?.append("\n\n")?.append(
            Component.translatable(MinecraftThemeScreenKeys.RELOAD_WARNING).withStyle(ChatFormatting.YELLOW),
        )
        undoButton?.tooltip = changes?.let(Tooltip::create)
        applyButton?.tooltip = applied?.let(Tooltip::create)
        doneButton?.tooltip = applied?.let(Tooltip::create)
        applyButton?.message = applyText(MinecraftClientConfigScreenKeys.APPLY)
        doneButton?.message = applyText(MinecraftClientConfigScreenKeys.DONE)
    }

    /**
     * 套用變更的按鈕文字。
     *
     * @param key 按鈕文字的翻譯鍵。
     * @return 按下後會重新載入資源包時為黃色的文字。
     */
    private fun applyText(key: String): Component = Component.translatable(key).also { if (theme.isChanged) it.withStyle(ChatFormatting.YELLOW) }

    /**
     * 列出尚未套用的變更。
     *
     * @return 與客戶端設定相同格式的變更清單。
     */
    private fun changes(): Component = Component.translatable(MinecraftClientConfigScreenKeys.CONFIG_CHANGES).withStyle(ChatFormatting.GOLD).also {
        it.appendValueChange(
            name = Component.translatable(MinecraftThemeScreenKeys.TITLE),
            from = themeName(theme.active),
            to = themeName(theme.chosen),
        )
    }

    /**
     * 主題在選單中的名稱。
     *
     * @param theme 主題。null 表示預設外觀。
     * @return 資源包名稱，或預設外觀的名稱。
     */
    private fun themeName(theme: ThemePack?): Component = theme?.title ?: Component.translatable(MinecraftThemeScreenKeys.DEFAULT)

    /**
     * 提醒所選主題的外觀被哪些資源包蓋住。
     *
     * @return 提醒。沒有被蓋住時為 null。
     */
    private fun coveredText(): Component? = theme.coveredBy.takeIf { it.isNotEmpty() }?.let { packs ->
        val names = ComponentUtils.formatList(packs, Component.translatable(MinecraftMessageKeys.LIST_SEPARATOR))
        Component.translatable(MinecraftThemeScreenKeys.COVERED, names)
    }

    /**
     * 依視窗尺寸與各段文字的行數建立版面。
     *
     * @return 畫面版面。
     */
    private fun layout(): ThemeScreenLayout {
        val frame = FormScreenLayout(
            windowWidth = width,
            windowHeight = height,
            hasPageSwitch = false,
            hasRuleRow = false,
            hasTabs = false,
        )

        /**
         * 計算文字換行後的行數。
         *
         * @param text 文字。
         * @return 行數。
         */
        fun lines(text: Component): Int = font.split(text, frame.contentWidth).size
        return ThemeScreenLayout(
            frame = frame,
            descriptionLines = lines(Component.translatable(MinecraftThemeScreenKeys.CHOOSE_DESCRIPTION)),
            warningLines = coveredText()?.let(::lines) ?: 0,
            packDescriptionLines = lines(Component.translatable(MinecraftThemeScreenKeys.OTHER_PACKS_DESCRIPTION)),
        )
    }

    /** 開啟遊戲的資源包頁面。返回時與原版相同，有更動就保存並重新載入，再回到這個畫面。 */
    private fun openResourcePacks() {
        val client = Minecraft.getInstance()
        client.setScreen(
            PackSelectionScreen(
                client.resourcePackRepository,
                { packs ->
                    client.options.updateResourcePacks(packs)
                    client.setScreen(this)
                },
                client.resourcePackDirectory,
                Component.translatable("resourcePack.title"),
            ),
        )
    }

    private companion object {
        /** 主題清單在 [DropdownOverlay] 中的識別值。 */
        const val DROPDOWN_KEY = "theme"

        /** 游標不在內容區時交給按鈕的座標。 */
        const val OUTSIDE = -1
    }
}

/** 更換主題失敗時的訊息翻譯鍵。成功時為 null。 */
private val ThemeSwitchResult.messageKey: String?
    get() = when (this) {
        ThemeSwitchResult.APPLIED -> null
        ThemeSwitchResult.UNAVAILABLE -> MinecraftThemeScreenKeys.UNAVAILABLE
        ThemeSwitchResult.RESTORED -> MinecraftThemeScreenKeys.RESTORED
        ThemeSwitchResult.RESTORE_FAILED -> MinecraftThemeScreenKeys.RESTORE_FAILED
    }
