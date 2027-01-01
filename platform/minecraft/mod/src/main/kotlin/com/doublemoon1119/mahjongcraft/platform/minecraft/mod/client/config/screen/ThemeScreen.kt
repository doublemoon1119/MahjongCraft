package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.PageArrowWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.PixelIcon
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScrollingTabs
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.SettingsFooterButtons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.UnsavedChangesConfirmationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.MarqueeState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.text.MarqueeText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRendererFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeDraft
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.showSystemToast
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.MinecraftThemeScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.packs.PackSelectionScreen
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentUtils

/**
 * 選擇主題的畫面，從客戶端設定開啟。以左右按鈕換主題，下方的預覽立即跟著改變，不必先套用。
 *
 * - 選擇後按套用或完成才更換，因為會重新載入資源包。這時兩個按鈕的文字變成黃色。
 * - 更換失敗時在底部顯示原因，並另外顯示通知，因為這個畫面可能已經關閉。
 *
 * @property parent 返回時顯示的畫面。
 * @param switcher 讀取與更換主題。
 * @param hudPreview 以範例內容繪製 HUD，供預覽使用。
 * @param automaticControlLabels 預覽中自動操作狀態的項目名稱。
 * @param sceneRenderers 建立預覽中場景的繪製器。
 * @param tileAssets 全部麻將牌的牌面，供預覽使用。
 */
internal class ThemeScreen(
    private val parent: Screen?,
    switcher: ThemeSwitcher,
    hudPreview: MahjongHudPreviewRenderer,
    automaticControlLabels: List<Component>,
    sceneRenderers: GuideSceneRendererFactory,
    tileAssets: MinecraftTileAssetRegistry,
) : MahjongScreen(Component.translatable(MinecraftThemeScreenKeys.TITLE)) {
    /** 尚未套用的主題。 */
    private val theme = ThemeDraft(switcher)

    /** 最近一次更換主題失敗的結果。 */
    private var failure: ThemeSwitchResult? = null

    /** 上一個 client tick 是否正在載入資源。 */
    private var reloading = false

    /** 下一個 client tick 是否需要重建元件。 */
    private var rebuildRequested = false

    /** 預覽使用的介面底圖。 */
    private val previewImages = ThemePreviewImages(switcher, PreviewTextures.Game)

    /** 預覽使用的物品、方塊與實體圖片。 */
    private val previewModels = ThemePreviewModels(
        switcher = switcher,
        current = { Minecraft.getInstance().resourceManager },
        textures = GamePreviewModelTextures(),
    )

    /** 繪製預覽框。 */
    private val preview = ThemePreviewRenderer(
        hud = hudPreview,
        sceneRenderers = sceneRenderers,
        automaticControlLabels = automaticControlLabels,
        images = previewImages,
        models = previewModels,
        screenBackground = ::renderScreenBackgroundIn,
    )

    /** 目前預覽的分類。 */
    private var category = ThemePreviewCategory.INTERFACE

    /** 建立各分類的頁面。 */
    private val previewPages = ThemePreviewPages(tiles = tileAssets, hudTileAssetKeys = preview.hudTileAssetKeys(tileAssets))

    /** 目前分類的頁面。 */
    private var pages = previewPages.of(category)

    /** 目前是這一類的第幾頁，從 0 開始。 */
    private var page = 0

    /** 目前這一頁在所選主題下的狀態。還沒準備時為 null。 */
    private var pageState: ThemePreviewModelState? = null

    /** 玩家拖動場景轉動的水平角度，換頁後保留。 */
    private var sceneYaw = 0f

    /** 是否正在拖動場景。 */
    private var draggingScene = false

    /** 底部狀態文字的跑馬燈進度。 */
    private val statusMarquee = MarqueeState()

    /** 資源包覆蓋提醒的跑馬燈進度。 */
    private val coveredMarquee = MarqueeState()

    /** 目前的畫面版面。 */
    private lateinit var layout: ThemeScreenLayout

    /** 預覽分類的頁籤列。 */
    private val tabs = ScrollingTabs { _, scroll -> layout.tabs.copy(scroll = scroll) }

    /** 所選主題的名稱。 */
    private var nameWidget: ThemeNameWidget? = null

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
        theme.load()
        layout = layout()
        addPager()
        addTabs()
        addPageArrows()
        addPackButton()
        addFooter()
        refreshChoice()
    }

    /** 離開畫面時釋放預覽貼圖。回到這個畫面時重新讀取。 */
    override fun removed() {
        previewImages.release()
        previewModels.release()
        preview.close()
        super.removed()
    }

    /** 建立換主題的左右按鈕與中間的主題名稱。 */
    private fun addPager() {
        /**
         * 建立換主題的按鈕。
         *
         * @param key 供旁白與提示框使用的翻譯鍵。
         * @param icon 按鈕圖示。
         * @param x 左界。
         * @param offset 按下後往後移的主題數量，負值往前。
         */
        fun button(key: String, icon: PixelIcon, x: Int, offset: Int) {
            val button = RestartableMarqueeButtonWidget.builder(Component.translatable(key)) { choose { theme.step(offset) } }
                .dimensions(x, layout.pagerTop, FormScreenLayout.BUTTON_HEIGHT, FormScreenLayout.BUTTON_HEIGHT)
                .build()
            button.icon = icon
            button.tooltip = Tooltip.create(Component.translatable(key))
            button.active = theme.choices.size > 1
            addRenderableWidget(button)
        }
        button(MinecraftThemeScreenKeys.PREVIOUS, PixelIcon.PREVIOUS_LEFT, layout.previousX, offset = -1)
        nameWidget = addRenderableWidget(ThemeNameWidget(layout.nameLeft, layout.pagerTop, layout.nameWidth, FormScreenLayout.BUTTON_HEIGHT))
        button(MinecraftThemeScreenKeys.NEXT, PixelIcon.OPEN_RIGHT, layout.nextX, offset = 1)
    }

    /** 建立預覽分類的頁籤。 */
    private fun addTabs() {
        val categories = ThemePreviewCategory.entries
        tabs.create(
            labels = categories.map { Component.translatable(it.translationKey) },
            selectedIndex = categories.indexOf(category),
            onSelect = { index ->
                category = categories[index]
                pages = previewPages.of(category)
                page = 0
                rebuildRequested = true
            },
        ).forEach(::addRenderableWidget)
    }

    /** 建立預覽框內的換頁箭頭。只有一頁時不建立。 */
    private fun addPageArrows() {
        if (pages.size <= 1 || layout.previewHeight <= 0) return
        listOf(
            Triple(MinecraftThemeScreenKeys.PREVIOUS_PAGE, PixelIcon.PAGE_LEFT, layout.previewLeft) to -1,
            Triple(MinecraftThemeScreenKeys.NEXT_PAGE, PixelIcon.PAGE_RIGHT, layout.nextPageX) to 1,
        ).forEach { (arrow, offset) ->
            val (key, icon, x) = arrow
            addRenderableWidget(
                PageArrowWidget(
                    x = x,
                    y = layout.pageArrowTop,
                    width = ThemeScreenLayout.PAGE_ARROW_WIDTH,
                    height = ThemeScreenLayout.PAGE_ARROW_HEIGHT.coerceAtMost(layout.previewHeight),
                    message = Component.translatable(key),
                    icon = icon,
                ) {
                    page = Math.floorMod(page + offset, pages.size)
                    refreshPage()
                },
            )
        }
    }

    /** 建立開啟資源包頁面的按鈕。 */
    private fun addPackButton() {
        val button = RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftThemeScreenKeys.OPEN_RESOURCE_PACKS)) { openResourcePacks() }
            .dimensions(layout.packButtonLeft, layout.packButtonTop, layout.packButtonWidth, FormScreenLayout.BUTTON_HEIGHT)
            .build()
        button.tooltip = Tooltip.create(Component.translatable(MinecraftThemeScreenKeys.OPEN_RESOURCE_PACKS_DESCRIPTION))
        addRenderableWidget(button)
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
        resetButton = button(SettingsFooterButtons.RESET, MinecraftClientConfigScreenKeys.RESET_DEFAULTS) { choose { theme.choose(null) } }
        undoButton = button(SettingsFooterButtons.UNDO, MinecraftClientConfigScreenKeys.UNDO) { choose(theme::undo) }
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

    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        renderScreenBackground(context, mouseX, mouseY, delta)
        renderContentBackground(context)
        ScreenRendering.title(context, font, title, width)
        ScreenRendering.tabLine(context, layout.tabs)
        preview.render(
            context = context,
            layout = layout,
            pages = pages,
            pageIndex = page,
            note = unchangedText(),
            placeholder = category.afterApplyKey?.takeIf { pageState?.isVisible == false }?.let(Component::translatable),
            yawOffset = sceneYaw,
        )
        renderStatus(context, mouseX, mouseY)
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
        renderWidgets(context, mouseX, mouseY, delta)
    }

    /**
     * 在預覽框下方寫出所選主題是否已經套用，下一行提醒外觀被哪些資源包蓋住。
     *
     * @param context 畫面繪製環境。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     */
    private fun renderStatus(context: GuiCanvas, mouseX: Int, mouseY: Int) {
        val left = layout.frame.contentLeft
        val changed = theme.isChanged
        val text = Component.translatable(if (changed) MinecraftThemeScreenKeys.NOT_APPLIED else MinecraftThemeScreenKeys.IN_USE)
        val lines = font.split(text, layout.statusWidth)
        lines.forEachIndexed { index, line ->
            val color = if (changed) ScreenRendering.WARNING_TEXT_COLOR else ScreenRendering.MUTED_TEXT_COLOR
            context.drawString(font, line, left, layout.statusTop + index * ThemeScreenLayout.LINE_HEIGHT, color)
        }
        val covered = coveredText() ?: return
        val top = layout.statusTop + lines.size * ThemeScreenLayout.LINE_HEIGHT
        val hovered = mouseX in left until left + layout.statusWidth && mouseY in top until top + font.lineHeight
        MarqueeText.draw(
            context = context,
            textRenderer = font,
            text = covered,
            left = left,
            width = layout.statusWidth,
            y = top,
            color = ScreenRendering.WARNING_TEXT_COLOR,
            state = coveredMarquee,
            subject = covered.string.takeIf { hovered },
        )
    }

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
     * 改變選擇，不立即套用。元件不重建，以鍵盤操作時停在同一個按鈕上。
     *
     * @param change 改變 [theme] 的選擇。
     */
    private fun choose(change: () -> Unit) {
        change()
        failure = null
        refreshChoice()
    }

    /** 依目前的選擇更新主題名稱、預覽與底部按鈕。 */
    private fun refreshChoice() {
        nameWidget?.let { widget ->
            widget.message = themeName(theme.chosen)
            widget.position = "${theme.chosenIndex + 1}/${theme.choices.size}"
            widget.tooltip = theme.chosen?.incompatibility?.let(Tooltip::create)
        }
        previewImages.show(themeId = theme.chosen?.id, activeId = theme.active?.id)
        previewModels.choose(themeId = theme.chosen?.id, activeId = theme.active?.id)
        refreshPage()
        refreshButtons()
    }

    /** 準備目前這一頁用到的圖片。 */
    private fun refreshPage() {
        pageState = previewModels.prepare(pages[page].content)
    }

    /** 視窗大小改變後，頁籤列捲到選中的頁籤。 */
    override fun resize(client: Minecraft, width: Int, height: Int) {
        tabs.revealSelectedNext()
        super.resize(client, width, height)
    }

    /** 滾輪在放不下的頁籤列上左右捲動。 */
    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean = tabs.mouseScrolled(ThemePreviewCategory.entries.size, mouseX, mouseY, amount) || super.mouseWheelScrolled(mouseX, mouseY, amount)

    /** 在可以轉動的場景上按下左鍵時開始拖動。 */
    override fun mouseButtonPressed(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (super.mouseButtonPressed(mouseX, mouseY, button)) return true
        val inPreview = mouseX >= layout.previewLeft && mouseX < layout.previewRight && mouseY >= layout.previewTop && mouseY < layout.previewBottom
        draggingScene = button == InputConstants.MOUSE_BUTTON_LEFT && inPreview && pages[page] is ThemePreviewPage.Scene && pageState?.isVisible == true
        return draggingScene
    }

    override fun mouseButtonDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        if (!draggingScene || button != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseButtonDragged(mouseX, mouseY, button, deltaX, deltaY)
        sceneYaw = (sceneYaw + deltaX.toFloat() * DEGREES_PER_PIXEL) % FULL_TURN_DEGREES
        return true
    }

    override fun mouseButtonReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (draggingScene && button == InputConstants.MOUSE_BUTTON_LEFT) {
            draggingScene = false
            return true
        }
        return super.mouseButtonReleased(mouseX, mouseY, button)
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
     * 主題顯示的名稱。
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
     * 說明所選主題沒有更換目前預覽的這一頁。
     *
     * @return 說明。選擇預設外觀，或主題有更換時為 null。
     */
    private fun unchangedText(): Component? {
        val files = theme.changedFiles ?: return null
        val isChanged = pageState?.files.orEmpty().any(files::contains)
        return Component.translatable(category.unchangedKey).takeUnless { isChanged }
    }

    /**
     * 依視窗尺寸建立版面。狀態列固定保留最長的狀態文字需要的行數，換主題時版面不變。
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
        val statusWidth = ThemeScreenLayout(frame = frame, statusLines = 1).statusWidth
        return ThemeScreenLayout(
            frame = frame,
            statusLines = font.split(Component.translatable(MinecraftThemeScreenKeys.NOT_APPLIED), statusWidth).size,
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
        /** 拖動一個 GUI 像素轉動的角度。 */
        const val DEGREES_PER_PIXEL = 1f

        /** 場景轉動一圈的角度。 */
        const val FULL_TURN_DEGREES = 360f
    }
}

/** 更換主題失敗時的訊息翻譯鍵。成功時為 null。 */
internal val ThemeSwitchResult.messageKey: String?
    get() = when (this) {
        ThemeSwitchResult.APPLIED -> null
        ThemeSwitchResult.UNAVAILABLE -> MinecraftThemeScreenKeys.UNAVAILABLE
        ThemeSwitchResult.RESTORED -> MinecraftThemeScreenKeys.RESTORED
        ThemeSwitchResult.RESTORE_FAILED -> MinecraftThemeScreenKeys.RESTORE_FAILED
    }
