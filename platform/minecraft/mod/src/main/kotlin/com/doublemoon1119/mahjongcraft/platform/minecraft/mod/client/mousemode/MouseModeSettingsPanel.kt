package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.render
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row.ConfigRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row.ConfigRowControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row.MouseModeConfigRows
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ControlTooltip
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.PixelIcon
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.pressMouseButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MinecraftMouseModeKeys
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component

/**
 * 滑鼠模式的設定按鈕，按下後展開目前用得到的選項。
 *
 * - 只用於遊玩的選項在旁觀時不列出，只用於旁觀的選項在遊玩時不列出。
 * - 選項改了馬上生效並保存，牌桌一直看得到，可以邊調邊看。
 * - 最下方可以編輯畫面配置，或開啟完整的客戶端設定。
 * - 設定、畫面大小或捲動位置改變時重新建立按鈕。
 *
 * @property controller 提供目前的設定並套用改變。
 * @property editLayout 開始在牌桌上編輯畫面配置。
 * @property openAllSettings 開啟完整的客戶端設定。
 */
internal class MouseModeSettingsPanel(
    private val controller: MouseModeController,
    private val editLayout: () -> Unit,
    private val openAllSettings: () -> Unit,
) {
    /**
     * 目前的按鈕是依什麼建立的，任何一項不同時重新建立。
     *
     * @property width 畫面寬度。
     * @property height 畫面高度。
     * @property maximumBottom 面板往下展開時最多到哪裡。
     * @property opener 設定按鈕的範圍。
     * @property config 設定。
     * @property maximumZoomPercent 最多能放大到多少。
     * @property spectating 是否正在旁觀。
     * @property scrollIndex 看得到的第一列。
     * @property isOpen 面板是否展開。
     */
    private data class Source(
        val width: Int,
        val height: Int,
        val maximumBottom: Int,
        val opener: ScreenRectangle,
        val config: MouseModeConfig,
        val maximumZoomPercent: Int,
        val spectating: Boolean,
        val scrollIndex: Int,
        val isOpen: Boolean,
    )

    /** 面板是否展開。 */
    var isOpen: Boolean = false
        private set

    /** 建立目前按鈕的依據。還沒建立時為 null。 */
    private var source: Source? = null

    /** 目前的位置。 */
    private var layout = MouseModeSettingsLayout(screenWidth = 0, screenHeight = 0, maximumBottom = 0, button = ScreenRectangle.empty(), rowCount = 0)

    /** 目前用得到的選項。 */
    private var rows: List<ConfigRow> = emptyList()

    /** 設定按鈕，以及展開時面板上的全部按鈕。 */
    private var buttons: List<RestartableMarqueeButtonWidget> = emptyList()

    /** 選項的捲動位置。 */
    private val scroll = ScrollState()

    /** 繪製與量測文字的字型。 */
    private val font: Font get() = Minecraft.getInstance().font

    /** 展開或收起。 */
    fun toggle() {
        isOpen = !isOpen
        endDrag()
    }

    /** 收起。 */
    fun close() {
        isOpen = false
        endDrag()
    }

    /**
     * 讓按鈕跟上目前的設定與畫面大小。
     *
     * @param width 畫面寬度。
     * @param height 畫面高度。
     * @param maximumBottom 面板往下展開時最多到哪裡。
     * @param opener 設定按鈕的範圍，大小為 [buttonSize]。
     */
    fun update(width: Int, height: Int, maximumBottom: Int, opener: ScreenRectangle) {
        val config = controller.settings
        val maximumZoom = controller.maximumZoomPercent
        val spectating = controller.isSpectating
        if (source == Source(width, height, maximumBottom, opener, config, maximumZoom, spectating, scroll.index, isOpen)) return
        rows = MouseModeConfigRows.sections(config, maximumZoom, controller::changeSettings).filterKeys { it.appliesTo(spectating) }.values.flatten()
        layout = MouseModeSettingsLayout(
            screenWidth = width,
            screenHeight = height,
            maximumBottom = maximumBottom,
            button = opener,
            rowCount = rows.size,
        )
        scroll.clamp(layout.scrollbar(scroll.index).maximumScroll)
        source = Source(width, height, maximumBottom, opener, config, maximumZoom, spectating, scroll.index, isOpen)
        buttons = listOf(openerButton(opener) { toggle() }.also { it.outlined = isOpen }) + if (isOpen) controls() + footer() else emptyList()
    }

    /** 看得到的各列的控制項。 */
    private fun controls(): List<RestartableMarqueeButtonWidget> = shownRows().flatMapIndexed { index, row ->
        ConfigRowControls.create(
            row = row,
            x = layout.controlLeft,
            y = layout.controlTop(index),
            width = MouseModeSettingsLayout.CONTROL_WIDTH,
            height = MouseModeSettingsLayout.CONTROL_HEIGHT,
            active = true,
        ).onEach { it.drawsDarkPlate = true }
    }

    /** 最下方的按鈕。 */
    private fun footer(): List<RestartableMarqueeButtonWidget> = listOf(
        footerButton(index = 0, labelKey = MinecraftMouseModeKeys.EDIT_LAYOUT, descriptionKey = MinecraftMouseModeKeys.EDIT_LAYOUT_DESCRIPTION, press = editLayout),
        footerButton(index = 1, labelKey = MinecraftMouseModeKeys.MORE_SETTINGS, descriptionKey = MinecraftMouseModeKeys.MORE_SETTINGS_DESCRIPTION, press = openAllSettings),
    )

    /** 建立最下方由左至右的第 [index] 顆按鈕。 */
    private fun footerButton(index: Int, labelKey: String, descriptionKey: String, press: () -> Unit): RestartableMarqueeButtonWidget = button(
        label = Component.translatable(labelKey),
        area = layout.footerButton(index, FOOTER_BUTTONS),
        press = press,
    ).also { it.setTooltip(Tooltip.create(ControlTooltip.description(Component.translatable(descriptionKey)))) }

    /** 看得到的選項。 */
    private fun shownRows(): List<ConfigRow> = rows.drop(scroll.index).take(layout.visibleRows)

    /**
     * 畫出按鈕與展開的面板。
     *
     * @param context 本幀繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     */
    fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        var trimmed: Component? = null
        if (isOpen) {
            val panel = layout.panel
            context.fillBackground(InterfaceBackground.WORLD_PLAYER_INFO, panel.left(), panel.top(), panel.right(), panel.bottom(), BACKGROUND_COLOR)
            context.renderOutline(panel.left(), panel.top(), panel.width(), panel.height(), OUTLINE_COLOR)
            shownRows().forEachIndexed { index, row ->
                val textTop = layout.controlTop(index) + (MouseModeSettingsLayout.CONTROL_HEIGHT - TEXT_HEIGHT) / 2
                val hovered = ScreenRendering.label(
                    context = context,
                    textRenderer = font,
                    label = row.name,
                    x = layout.labelLeft,
                    y = textTop,
                    maximumWidth = layout.labelWidth,
                    mouseX = mouseX,
                    mouseY = mouseY,
                )
                if (hovered != null) trimmed = hovered
                if (row is ConfigRow.Number) {
                    context.drawCenteredString(
                        font = font,
                        text = row.text(row.value),
                        centerX = layout.controlLeft + MouseModeSettingsLayout.CONTROL_WIDTH / 2,
                        y = textTop,
                        color = ScreenRendering.TEXT_COLOR,
                    )
                }
            }
            VerticalScrollbar.render(context, layout.scrollbarLeft, layout.scrollbar(scroll.index))
        }
        buttons.forEach { it.render(context, mouseX, mouseY, delta) }
        trimmed?.let { context.renderTooltip(font, it, mouseX, mouseY) }
    }

    /**
     * 游標是否在設定按鈕或展開的面板上，這時點擊與滾輪不會傳到後面的牌桌。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @return 在上面時為 true。
     */
    fun contains(mouseX: Double, mouseY: Double): Boolean = layout.button.covers(mouseX, mouseY) || isOpen && layout.panel.covers(mouseX, mouseY)

    /**
     * 按下滑鼠。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param button 滑鼠按鈕。右鍵選擇上一個選項。
     */
    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) {
        val scrollbar = layout.scrollbar(scroll.index)
        val overScrollbar = isOpen && scrollbar.maximumScroll > 0 && layout.isOverScrollbar(mouseX, mouseY)
        if (scroll.handlePress(button, overScrollbar, mouseY, scrollbar, onScrolled = {})) return
        buttons.firstOrNull { it.isMouseOver(mouseX, mouseY) }?.pressMouseButton(mouseX, mouseY, button)
    }

    /**
     * 拖曳捲軸。
     *
     * @param mouseY 滑鼠的垂直位置。
     * @param button 滑鼠按鈕。
     * @return 正在拖曳捲軸時為 true。
     */
    fun mouseDragged(mouseY: Double, button: Int): Boolean = scroll.handleDrag(button, mouseY, layout = { layout.scrollbar(scroll.index) }, onScrolled = {})

    /** 結束捲軸的拖曳。 */
    fun endDrag() = scroll.endDrag()

    /**
     * 以滾輪捲動選項。
     *
     * @param amount 捲動量，往上為正。
     */
    fun mouseScrolled(amount: Double) {
        scroll.scrollBy(amount, layout.scrollbar(scroll.index).maximumScroll)
    }

    /**
     * 一顆按鈕的中心，供自動測試把游標放在上面。
     *
     * @param label 按鈕上的文字。
     * @param occurrence 相同文字的按鈕中由上而下的第幾顆，從 0 開始。
     * @return 按鈕中心的 GUI 座標。沒有這顆按鈕時為 null。
     */
    fun buttonCenter(label: String, occurrence: Int): Pair<Int, Int>? = buttons.filter { it.message.string == label }.getOrNull(occurrence)
        ?.let { it.x + it.width / 2 to it.y + it.height / 2 }

    internal companion object {
        /** 設定按鈕上的文字。 */
        private val OPENER_LABEL: Component = Component.translatable(MinecraftMouseModeKeys.SETTINGS)

        /**
         * 設定按鈕的大小，依目前語言的文字而定。
         *
         * @return 寬度與高度。
         */
        fun buttonSize(): Pair<Int, Int> {
            val textWidth = Minecraft.getInstance().font.width(OPENER_LABEL)
            return RestartableMarqueeButtonWidget.buttonWidth(textWidth) + RestartableMarqueeButtonWidget.leadingIconSpace(PixelIcon.SETTINGS) to MouseModeSettingsLayout.BUTTON_HEIGHT
        }

        /**
         * 畫出不能按的設定按鈕，用於編輯它的位置。
         *
         * @param context 本幀繪製環境。
         * @param area 按鈕的範圍，大小為 [buttonSize]。
         * @param opacity 不透明度。
         */
        fun drawButton(context: GuiCanvas, area: ScreenRectangle, opacity: Float) {
            openerButton(area) {}.also { it.setAlpha(opacity) }.render(context, NO_POINTER, NO_POINTER, 0f)
        }

        /** 建立設定按鈕。 */
        private fun openerButton(area: ScreenRectangle, press: () -> Unit): RestartableMarqueeButtonWidget = button(OPENER_LABEL, area, press).also { it.leadingIcon = PixelIcon.SETTINGS }

        /** 建立一顆深色按鈕。 */
        private fun button(label: Component, area: ScreenRectangle, press: () -> Unit): RestartableMarqueeButtonWidget = RestartableMarqueeButtonWidget
            .builder(label) { press() }
            .dimensions(area.left(), area.top(), area.width(), area.height())
            .build()
            .also { it.drawsDarkPlate = true }

        /** 游標不在按鈕上時的座標。 */
        private const val NO_POINTER: Int = -1

        /** 最下方有幾顆按鈕。 */
        private const val FOOTER_BUTTONS: Int = 2

        /** 文字的可見高度。 */
        private const val TEXT_HEIGHT: Int = 8

        /** 面板的底色，深到後面的資訊不會透出來。 */
        private const val BACKGROUND_COLOR: Int = 0xF0101820.toInt()

        /** 面板外框的顏色。 */
        private const val OUTLINE_COLOR: Int = 0xFF46505C.toInt()
    }
}
