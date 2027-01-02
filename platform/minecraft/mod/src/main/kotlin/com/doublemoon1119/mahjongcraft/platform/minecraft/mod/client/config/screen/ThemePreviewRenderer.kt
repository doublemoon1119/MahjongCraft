package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.currentItemIcons
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.render
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CardBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownListLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOverlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TabStripLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TabWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.indicator.PageIndicator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRendererFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenPosition
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import kotlin.math.floor

/**
 * 繪製主題預覽框的內容：這一頁的範例、頁名與換頁指示器。
 *
 * - 範例使用遊戲中相同的元件與繪製程式，只換成固定的內容，不能操作。
 * - 範例以原尺寸置中，預覽框放不下時整頁縮小。場景放大到預覽框的大小。
 *
 * @property hud 以範例內容繪製 HUD。
 * @param sceneRenderers 建立場景的繪製器。
 * @property automaticControlLabels 自動操作狀態要列出的項目名稱。
 * @property images 所選主題的介面底圖。
 * @property models 所選主題的物品、方塊與實體圖片。
 * @property screenBackground 畫出畫面的底。
 */
internal class ThemePreviewRenderer(
    private val hud: MahjongHudPreviewRenderer,
    sceneRenderers: GuideSceneRendererFactory,
    private val automaticControlLabels: List<Component>,
    private val images: ThemePreviewImages,
    private val models: ThemePreviewModels,
    private val screenBackground: ScreenBackground,
) : AutoCloseable {
    /** 繪製場景。 */
    private val scenes = sceneRenderers.create()

    /** 操作面板的範例，省略上方的觸發牌，讓面板在預覽框中大一點。 */
    private val scenario = HudPreviewScenario.CALL.let { it.copy(prompt = it.prompt.copy(triggerTileAssetKey = null)) }

    /** 滑鼠模式的範例。 */
    private val mouseMode = MouseModeDemoRenderer(hud, MouseModeDemoRenderer.Contents.THEME)

    /**
     * HUD 範例中出現的牌面。
     *
     * @param tiles 牌面資源。
     * @return 牌面資源鍵。
     */
    fun hudTileAssetKeys(tiles: MinecraftTileAssetRegistry): Set<String> = hud.tileAssetKeys(scenario, tiles)

    /**
     * 繪製預覽框。
     *
     * @param context 畫面繪製環境。
     * @param layout 主題畫面的版面。
     * @param pages 目前分類的頁面。
     * @param pageIndex 目前是這一類的第幾頁，從 0 開始。
     * @param note 頁名上方的說明。沒有時為 null。
     * @param placeholder 代替範例的說明。可以看到範例時為 null。
     * @param yawOffset 玩家拖動場景轉動的水平角度。
     */
    fun render(
        context: GuiCanvas,
        layout: ThemeScreenLayout,
        pages: List<ThemePreviewPage>,
        pageIndex: Int,
        note: Component?,
        placeholder: Component?,
        yawOffset: Float,
    ) {
        val top = layout.previewTop
        // 固定留下說明的位置，換到沒有更換這一頁的主題時，範例不會移動或縮放。
        val height = layout.previewHeight - layout.captionHeight(captionLines(pages, hasNote = true))
        if (height <= 0) return
        context.enableScissor(layout.previewLeft, top, layout.previewRight, layout.previewBottom)
        context.fill(layout.previewLeft, top, layout.previewRight, layout.previewBottom, WORLD_COLOR)
        images.draw {
            if (placeholder != null) {
                screenBackground.draw(context, layout.previewLeft, top, layout.previewWidth, layout.previewHeight)
                renderPlaceholder(context, layout, height, placeholder)
            } else {
                renderPage(context, layout, height, pages[pageIndex], yawOffset)
            }
            // 底圖與文字分別累積在不同的緩衝，換回原本的底圖前先全部送出。
            context.flush()
        }
        context.layer(CAPTION_Z) {
            renderCaption(context, layout, pages, pageIndex, note)
            context.renderOutline(layout.previewLeft, top - 1, layout.previewWidth, layout.previewHeight + 1, FRAME_COLOR)
        }
        context.disableScissor()
    }

    /** 釋放繪製場景使用的實體。 */
    override fun close() = scenes.close()

    /**
     * 畫出一頁的範例。
     *
     * @param context 畫面繪製環境。
     * @param layout 主題畫面的版面。
     * @param height 可用高度，從預覽框頂端開始。
     * @param page 頁面。
     * @param yawOffset 玩家拖動場景轉動的水平角度。
     */
    private fun renderPage(context: GuiCanvas, layout: ThemeScreenLayout, height: Int, page: ThemePreviewPage, yawOffset: Float) {
        val sample = (page as? ThemePreviewPage.Interface)?.sample
        if (sample == InterfacePreviewSample.HUD) {
            context.flush()
            models.draw {
                renderHud(context, layout, height)
                context.flush()
            }
            return
        }
        screenBackground.draw(context, layout.previewLeft, layout.previewTop, layout.previewWidth, layout.previewHeight)
        if (sample == InterfacePreviewSample.MOUSE_MODE) {
            context.flush()
            models.draw {
                val left = layout.previewLeft + ThemeScreenLayout.PAGE_ARROW_WIDTH
                mouseMode.render(context, scenes, ScreenRectangle(left, layout.previewTop, layout.previewWidth - ThemeScreenLayout.PAGE_ARROW_WIDTH * 2, height))
                context.flush()
            }
            return
        }
        when (page) {
            is ThemePreviewPage.Interface -> fit(context, layout, height, MENU_WIDTH, MENU_HEIGHT) { renderMenus(context) }
            is ThemePreviewPage.Scene -> {
                // 先送出畫面的底，換上預覽圖片期間只畫場景。
                context.flush()
                models.draw {
                    scenes.render(
                        context = context,
                        scene = page.scene,
                        left = layout.previewLeft + ThemeScreenLayout.PAGE_ARROW_WIDTH,
                        top = layout.previewTop,
                        width = layout.previewWidth - ThemeScreenLayout.PAGE_ARROW_WIDTH * 2,
                        height = height,
                        mouseX = NO_POINTER,
                        mouseY = NO_POINTER,
                        yawOffset = yawOffset,
                    )
                    context.flush()
                }
            }
            is ThemePreviewPage.Items -> {
                context.flush()
                models.draw {
                    renderItems(context, layout, height, page)
                    context.flush()
                }
            }
        }
    }

    /**
     * 畫出一頁物品圖示。放得下時以整數倍放大，圖示才不會模糊。
     *
     * @param context 畫面繪製環境。
     * @param layout 主題畫面的版面。
     * @param height 可用高度，從預覽框頂端開始。
     * @param page 頁面。
     */
    private fun renderItems(context: GuiCanvas, layout: ThemeScreenLayout, height: Int, page: ThemePreviewPage.Items) {
        fit(context, layout, height, ThemePreviewItemGrid.WIDTH, ThemePreviewItemGrid.height(page.stacks.size), enlarge = true) {
            val icons = page.stacks.mapIndexed { index, stack ->
                val column = index % ThemePreviewItemGrid.COLUMNS
                val row = index / ThemePreviewItemGrid.COLUMNS
                val left = column * ThemePreviewItemGrid.CELL_SIZE + ThemePreviewItemGrid.ICON_INSET
                val top = row * ThemePreviewItemGrid.CELL_SIZE + ThemePreviewItemGrid.ICON_INSET
                context.fill(left, top, left + ThemePreviewItemGrid.ICON_SIZE, top + ThemePreviewItemGrid.ICON_SIZE, SLOT_COLOR)
                stack to ScreenPosition(left, top)
            }
            context.currentItemIcons(icons)
        }
    }

    /**
     * 在預覽框中央寫出說明。
     *
     * @param context 畫面繪製環境。
     * @param layout 主題畫面的版面。
     * @param height 可用高度，從預覽框頂端開始。
     * @param text 說明。
     */
    private fun renderPlaceholder(context: GuiCanvas, layout: ThemeScreenLayout, height: Int, text: Component) {
        val font = Minecraft.getInstance().font
        val lines = font.split(text, (layout.previewWidth - (ThemeScreenLayout.PAGE_ARROW_WIDTH + MARGIN) * 2).coerceAtLeast(1))
        val top = layout.previewTop + (height - lines.size * ThemeScreenLayout.LINE_HEIGHT) / 2
        lines.forEachIndexed { index, line ->
            context.drawCenteredString(font, line, layout.previewLeft + layout.previewWidth / 2, top + index * ThemeScreenLayout.LINE_HEIGHT, ScreenRendering.TEXT_COLOR)
        }
    }

    /**
     * 把固定大小的內容置中放進箭頭之間的範圍，放不下時縮小。
     *
     * @param context 畫面繪製環境。
     * @param layout 主題畫面的版面。
     * @param height 可用高度，從預覽框頂端開始。
     * @param contentWidth 內容寬度。
     * @param contentHeight 內容高度。
     * @param enlarge 空間足夠時是否以整數倍放大。
     * @param draw 以 (0, 0) 為左上角繪製內容。
     */
    private fun fit(
        context: GuiCanvas,
        layout: ThemeScreenLayout,
        height: Int,
        contentWidth: Int,
        contentHeight: Int,
        enlarge: Boolean = false,
        draw: () -> Unit,
    ) {
        val scale = scale(layout, height, contentWidth, contentHeight, enlarge)
        if (scale <= 0f) return
        val left = layout.previewLeft + (layout.previewWidth - contentWidth * scale) / 2
        val top = layout.previewTop + (height - contentHeight * scale) / 2
        context.pushPose()
        if (scale >= 1f) {
            // 沒有縮小時對齊整數座標，文字與圖示才不會模糊。
            context.translate(left.toInt().toFloat(), top.toInt().toFloat())
        } else {
            context.translate(left, top)
        }
        context.scale(scale, scale)
        draw()
        context.popPose()
    }

    /**
     * 內容放進箭頭之間的範圍所需的縮放比例。
     *
     * @param layout 主題畫面的版面。
     * @param height 可用高度。
     * @param contentWidth 內容寬度。
     * @param contentHeight 內容高度。
     * @param enlarge 空間足夠時是否以整數倍放大。
     * @return 放得下時為 1 或放大的整數倍，否則為縮小的比例。完全沒有空間時不大於 0。
     */
    private fun scale(layout: ThemeScreenLayout, height: Int, contentWidth: Int, contentHeight: Int, enlarge: Boolean = false): Float {
        val availableWidth = layout.previewWidth - (ThemeScreenLayout.PAGE_ARROW_WIDTH + MARGIN) * 2
        val availableHeight = height - MARGIN * 2
        val available = minOf(availableWidth / contentWidth.toFloat(), availableHeight / contentHeight.toFloat())
        return if (enlarge && available >= 1f) floor(available) else minOf(1f, available)
    }

    /**
     * 畫出頁籤、卡片、按鈕與展開的下拉選單，總大小是 [MENU_WIDTH] × [MENU_HEIGHT]。
     *
     * @param context 畫面繪製環境。
     */
    private fun renderMenus(context: GuiCanvas) {
        val strip = TabStripLayout(left = 0, width = MENU_WIDTH, top = 0, tabCount = TAB_KEYS.size)
        TAB_KEYS.forEachIndexed { index, key ->
            val selected = index == 0
            TabWidget(
                x = strip.tabX(index),
                y = strip.tabY(selected),
                width = strip.tabWidth,
                height = strip.tabHeight(selected),
                message = Component.translatable(key),
                selected = selected,
                clipLeft = strip.left,
                clipRight = strip.right,
            ) {}.render(context, NO_POINTER, NO_POINTER, 0f)
        }
        ScreenRendering.tabLine(context, strip)

        renderCard(context, CONTENT_TOP, MinecraftClientConfigScreenKeys.TILE_LABELS, hovered = false)
        renderCard(context, CONTENT_TOP + CARD_HEIGHT + SPACING, MinecraftClientConfigScreenKeys.HUD_LAYOUT_DISCARD_ANALYSIS, hovered = true)
        val buttonTop = CONTENT_TOP + (CARD_HEIGHT + SPACING) * 2
        val buttonWidth = (COLUMN_WIDTH - SPACING) / 2
        button(MinecraftClientConfigScreenKeys.APPLY, left = 0, top = buttonTop, width = buttonWidth).render(context, NO_POINTER, NO_POINTER, 0f)
        val disabled = button(MinecraftClientConfigScreenKeys.UNDO, left = buttonWidth + SPACING, top = buttonTop, width = buttonWidth)
        disabled.active = false
        disabled.render(context, NO_POINTER, NO_POINTER, 0f)
        renderSelector(context)
    }

    /**
     * 畫出一張卡片。
     *
     * @param context 畫面繪製環境。
     * @param top 上界。
     * @param key 卡片文字的翻譯鍵。
     * @param hovered 是否畫成游標停留的樣子。
     */
    private fun renderCard(context: GuiCanvas, top: Int, key: String, hovered: Boolean) {
        context.fillBackground(
            background = if (hovered) InterfaceBackground.CARD_HOVER else InterfaceBackground.CARD,
            left = 0,
            top = top,
            right = COLUMN_WIDTH,
            bottom = top + CARD_HEIGHT,
            color = if (hovered) CardBackground.HOVER_COLOR else CardBackground.COLOR,
        )
        val textTop = top + (CARD_HEIGHT - FormScreenLayout.VISIBLE_TEXT_HEIGHT) / 2
        ScreenRendering.label(
            context = context,
            textRenderer = Minecraft.getInstance().font,
            label = Component.translatable(key),
            x = CARD_PADDING,
            y = textTop,
            maximumWidth = COLUMN_WIDTH - CARD_PADDING * 2,
            mouseX = NO_POINTER,
            mouseY = NO_POINTER,
        )
    }

    /**
     * 畫出展開的下拉選單。
     *
     * @param context 畫面繪製環境。
     */
    private fun renderSelector(context: GuiCanvas) {
        val selector = button(SELECTOR_KEYS.first(), left = MENU_WIDTH - COLUMN_WIDTH, top = CONTENT_TOP, width = COLUMN_WIDTH)
        selector.selectorExpanded = { true }
        selector.render(context, NO_POINTER, NO_POINTER, 0f)
        val list = DropdownOverlay()
        list.toggle(
            key = Unit,
            anchor = selector,
            options = SELECTOR_KEYS.map { DropdownOption(Component.translatable(it)) },
            selectedIndex = 0,
        ) {}
        list.render(context, Minecraft.getInstance().font, MEASURE_HEIGHT, NO_POINTER, NO_POINTER)
    }

    /**
     * 建立只供觀看的按鈕。
     *
     * @param key 按鈕文字的翻譯鍵。
     * @param left 左界。
     * @param top 上界。
     * @param width 寬度。
     * @return 按鈕。
     */
    private fun button(key: String, left: Int, top: Int, width: Int): RestartableMarqueeButtonWidget = RestartableMarqueeButtonWidget
        .builder(Component.translatable(key)) {}
        .dimensions(left, top, width, FormScreenLayout.BUTTON_HEIGHT)
        .build()

    /**
     * 畫出操作面板、手牌分析與自動操作狀態。後兩者排在操作面板下方，高度不足時改排在右側。
     *
     * @param context 畫面繪製環境。
     * @param layout 主題畫面的版面。
     * @param height 可用高度，從預覽框頂端開始。
     */
    private fun renderHud(context: GuiCanvas, layout: ThemeScreenLayout, height: Int) {
        /**
         * 量測一種 HUD 在目前畫面上的尺寸。
         *
         * @param element HUD 類型。
         * @return 尺寸。沒有內容時為 0 × 0。
         */
        fun size(element: HudElement): MahjongHudPreviewSize = hud.size(element, scenario, automaticControlLabels, context.guiWidth(), context.guiHeight())
            ?: MahjongHudPreviewSize(width = 0, height = 0)
        val decision = size(HudElement.DECISION)
        val analysis = size(HudElement.ANALYSIS)
        val automatic = size(HudElement.AUTOMATIC_CONTROL)
        val rowWidth = maxOf(decision.width, analysis.width + SPACING + automatic.width)
        val rowHeight = maxOf(analysis.height, automatic.height)
        val stackedHeight = decision.height + SPACING + rowHeight
        val sideWidth = maxOf(analysis.width, automatic.width)
        val sideHeight = analysis.height + SPACING + automatic.height
        val besideWidth = decision.width + SPACING + sideWidth
        val besideHeight = maxOf(decision.height, sideHeight)

        /**
         * 畫出一種 HUD。
         *
         * @param element HUD 類型。
         * @param left 左界。
         * @param top 上界。
         */
        fun draw(element: HudElement, left: Int, top: Int) = hud.renderAt(context, element, scenario, automaticControlLabels, left, top)
        if (scale(layout, height, rowWidth, stackedHeight) >= scale(layout, height, besideWidth, besideHeight)) {
            fit(context, layout, height, rowWidth, stackedHeight) {
                val rowLeft = (rowWidth - analysis.width - SPACING - automatic.width) / 2
                val rowTop = decision.height + SPACING
                draw(HudElement.DECISION, left = (rowWidth - decision.width) / 2, top = 0)
                draw(HudElement.ANALYSIS, left = rowLeft, top = rowTop + (rowHeight - analysis.height) / 2)
                draw(HudElement.AUTOMATIC_CONTROL, left = rowLeft + analysis.width + SPACING, top = rowTop + (rowHeight - automatic.height) / 2)
            }
        } else {
            fit(context, layout, height, besideWidth, besideHeight) {
                val sideLeft = decision.width + SPACING
                val sideTop = (besideHeight - sideHeight) / 2
                draw(HudElement.DECISION, left = 0, top = (besideHeight - decision.height) / 2)
                draw(HudElement.ANALYSIS, left = sideLeft + (sideWidth - analysis.width) / 2, top = sideTop)
                draw(HudElement.AUTOMATIC_CONTROL, left = sideLeft + (sideWidth - automatic.width) / 2, top = sideTop + analysis.height + SPACING)
            }
        }
    }

    /**
     * 在預覽框底部畫出說明、頁名與換頁指示器。這一類只有一頁時只畫說明。
     *
     * @param context 畫面繪製環境。
     * @param layout 主題畫面的版面。
     * @param pages 目前分類的頁面。
     * @param pageIndex 目前的頁數，從 0 開始。
     * @param note 說明。沒有時為 null。
     */
    private fun renderCaption(context: GuiCanvas, layout: ThemeScreenLayout, pages: List<ThemePreviewPage>, pageIndex: Int, note: Component?) {
        val font = Minecraft.getInstance().font
        val count = pages.size
        val lines = captionLines(pages, hasNote = note != null)
        if (lines == 0) return
        val centerX = layout.previewLeft + layout.previewWidth / 2
        val top = layout.previewBottom - layout.captionHeight(lines)
        context.fill(layout.previewLeft, top, layout.previewRight, layout.previewBottom, CAPTION_COLOR)
        context.fill(layout.previewLeft, top, layout.previewRight, top + 1, DIVIDER_COLOR)
        note?.let { context.drawCenteredString(font, it, centerX, top + CAPTION_TEXT_TOP, ScreenRendering.MUTED_TEXT_COLOR) }
        if (count == 1) return
        val textTop = layout.previewBottom - ThemeScreenLayout.CAPTION_LINE_HEIGHT + CAPTION_TEXT_TOP
        val name = pages[pageIndex].name
        val nameWidth = font.width(name)
        if (count > MAXIMUM_DOTS) {
            val number = "${pageIndex + 1}/$count"
            val left = centerX - (nameWidth + CAPTION_GAP + font.width(number)) / 2
            context.drawString(font, name, left, textTop, ScreenRendering.TEXT_COLOR)
            context.drawString(font, number, left + nameWidth + CAPTION_GAP, textTop, ScreenRendering.MUTED_TEXT_COLOR)
            return
        }
        val left = centerX - (nameWidth + CAPTION_GAP + PageIndicator.width(count).toInt()) / 2
        context.drawString(font, name, left, textTop, ScreenRendering.TEXT_COLOR)
        PageIndicator.draw(
            context = context,
            count = count,
            current = pageIndex,
            left = (left + nameWidth + CAPTION_GAP).toFloat(),
            top = textTop + (FormScreenLayout.VISIBLE_TEXT_HEIGHT - PageIndicator.DOT_SIZE) / 2,
        )
    }

    /**
     * 預覽框底部文字的行數。
     *
     * @param pages 目前分類的頁面。
     * @param hasNote 是否有說明。
     * @return 行數。
     */
    private fun captionLines(pages: List<ThemePreviewPage>, hasNote: Boolean): Int = (if (pages.size > 1) 1 else 0) + if (hasNote) 1 else 0

    /** 在一塊範圍內畫出畫面的底。 */
    internal fun interface ScreenBackground {
        /**
         * 畫出畫面的底。
         *
         * @param context 畫面繪製環境。
         * @param left 左界。
         * @param top 上界。
         * @param width 寬度。
         * @param height 高度。
         */
        fun draw(context: GuiCanvas, left: Int, top: Int, width: Int, height: Int)
    }

    private companion object {
        /** 代替遊戲畫面墊在最後方的顏色，讓半透明的底看得出深淺。 */
        const val WORLD_COLOR = 0xFF64705E.toInt()

        /** 預覽框的外框顏色。 */
        const val FRAME_COLOR = 0xFFFFFFFF.toInt()

        /** 預覽內容與頁名之間分隔線的顏色，比外框淡。 */
        const val DIVIDER_COLOR = 0x66FFFFFF

        /** 物品圖示後方的底色，與物品欄的格子相同，透明牌才看得清楚。 */
        const val SLOT_COLOR = 0xFF8B8B8B.toInt()

        /** 頁名後方的底色。 */
        const val CAPTION_COLOR = 0xB0000000.toInt()

        /** 範例不跟隨游標，以畫面外的座標畫出沒有游標停留效果的元件。 */
        const val NO_POINTER = -1

        /** 頁名繪製的 Z 位移，蓋過範例中的下拉選單。 */
        const val CAPTION_Z = 350f

        /** 頁名文字與所在行上緣的距離。 */
        const val CAPTION_TEXT_TOP = 3

        /** 頁名與指示器的間距。 */
        const val CAPTION_GAP = 6

        /** 指示器最多顯示的圓點數。頁數更多時改用數字。 */
        const val MAXIMUM_DOTS = 8

        /** 內容與預覽框邊緣至少保留的距離。 */
        const val MARGIN = 4

        /** 範例元件之間的間距。 */
        const val SPACING = 4

        /** 選單範例的寬度。 */
        const val MENU_WIDTH = 300

        /** 選單範例每一欄的寬度。 */
        const val COLUMN_WIDTH = 146

        /** 卡片高度。 */
        const val CARD_HEIGHT = 18

        /** 卡片文字與左右邊緣的距離。 */
        const val CARD_PADDING = 6

        /** 頁籤列下方內容的上界。 */
        const val CONTENT_TOP = TabStripLayout.SELECTED_HEIGHT + 1 + SPACING

        /** 範例頁籤的名稱，第一個是選取的頁籤。 */
        val TAB_KEYS = listOf(
            MinecraftClientConfigScreenKeys.CATEGORY_HUD,
            MinecraftClientConfigScreenKeys.CATEGORY_GAME_PANELS,
            MinecraftClientConfigScreenKeys.CATEGORY_VISUAL_FEEDBACK,
        )

        /** 範例下拉選單的選項，第一個是目前的選項。 */
        val SELECTOR_KEYS = listOf(
            MinecraftClientConfigScreenKeys.HUD_LAYOUT_VISIBILITY_OUTLINE,
            MinecraftClientConfigScreenKeys.HUD_LAYOUT_VISIBILITY_HIDDEN,
        )

        /** 選單範例的高度，由左右兩欄中較高的一欄決定。 */
        val MENU_HEIGHT = CONTENT_TOP + maxOf(
            a = (CARD_HEIGHT + SPACING) * 2 + FormScreenLayout.BUTTON_HEIGHT,
            b = FormScreenLayout.BUTTON_HEIGHT + SELECTOR_KEYS.size * DropdownListLayout.OPTION_HEIGHT + DropdownListLayout.BORDER * 2,
        )

        /** 計算下拉清單位置所用的視窗高度，足夠讓清單往下展開。 */
        const val MEASURE_HEIGHT = 1000
    }
}
