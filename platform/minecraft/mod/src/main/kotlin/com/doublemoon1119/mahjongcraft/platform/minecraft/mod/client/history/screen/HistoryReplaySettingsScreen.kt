package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ControlTooltip
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.DropdownOverlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormRowScrolling
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence

/**
 * 牌譜回放的設定子頁，例如可見性與音效：每列左邊是名稱、右邊是選擇器，改了立即生效，可以用標題列分段。
 * 底部是「恢復預設值」與「完成」。
 *
 * @param title 畫面標題。
 * @property session 此畫面所屬的共用瀏覽 session。
 * @property replay 開啟此畫面的回放畫面，完成後回到它。
 * @property subtitle 標題下方的一行文字。沒有時為 null。
 */
internal abstract class HistoryReplaySettingsScreen(
    title: Component,
    protected val session: HistoryBrowseSession,
    private val replay: HistoryReplayScreen,
    private val subtitle: Component? = null,
) : MahjongScreen(title) {
    /** 由上到下的列。 */
    protected abstract val rows: List<HistoryReplaySettingRow>

    /** 是否所有設定都是預設值。 */
    protected abstract val isDefault: Boolean

    /** 所有設定恢復預設值。 */
    protected abstract fun reset()

    /** 各列的選擇器。標題列沒有。 */
    private val selectors = mutableMapOf<HistoryReplaySettingRow.Choice, RestartableMarqueeButtonWidget>()

    /** 選擇器展開的清單。 */
    private val dropdown = DropdownOverlay()

    /** 第一個可見列與捲軸拖曳狀態。 */
    private val scroll = ScrollState()

    /** 欄位的滾輪、捲軸與下拉清單滑鼠處理。 */
    private val rowScrolling = FormRowScrolling(scroll = scroll, dropdown = dropdown, layout = { layout }, rowCount = { rows.size }, placeRows = ::placeRows)

    /** 恢復預設值按鈕。 */
    private var resetButton: RestartableMarqueeButtonWidget? = null

    /** 目前畫面的版面。有副標題時在標題下方留一行。 */
    private val layout: FormScreenLayout
        get() = FormScreenLayout(windowWidth = width, windowHeight = height, hasPageSwitch = false, hasRuleRow = false, hasTabs = false, headerHeight = if (subtitle == null) 0 else HEADER_HEIGHT)

    override fun init() {
        dropdown.close()
        selectors.clear()
        scroll.endDrag()
        rows.filterIsInstance<HistoryReplaySettingRow.Choice>().forEach { row ->
            lateinit var selector: RestartableMarqueeButtonWidget
            selector = RestartableMarqueeButtonWidget.builder(Component.empty()) { toggle(row, selector) }.build()
            selector.selectorExpanded = { dropdown.isOpenFor(row) }
            selectors[row] = addRenderableWidget(selector)
        }
        scroll.clamp(rowScrolling.maximumScroll())
        val footer = layout.footer(buttonCount = 2)
        resetButton = addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SETTINGS_RESET)) { reset() }
                .dimensions(footer.buttonX(0), layout.footerY, footer.buttonWidth(0), FormScreenLayout.BUTTON_HEIGHT)
                .build(),
        )
        addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftHistoryScreenKeys.REPLAY_SETTINGS_DONE)) { onClose() }
                .dimensions(footer.buttonX(1), layout.footerY, footer.buttonWidth(1), FormScreenLayout.BUTTON_HEIGHT)
                .build(),
        )
        placeRows()
    }

    /** 依捲動位置擺放每一列的選擇器，捲出可見範圍的列隱藏。 */
    private fun placeRows() {
        val layout = layout
        rows.forEachIndexed { index, row ->
            val selector = selectors[row] ?: return@forEachIndexed
            val visibleIndex = index - scroll.index
            selector.visible = visibleIndex in 0 until layout.visibleFieldCount
            selector.x = layout.controlLeft
            selector.y = layout.fieldControlY(layout.fieldRowTop(visibleIndex.coerceAtLeast(0)))
            selector.width = layout.controlWidth
        }
    }

    /**
     * 展開或收起一列的選項清單。
     *
     * @param row 選擇器所在的列。
     * @param selector 選擇器按鈕。
     */
    private fun toggle(row: HistoryReplaySettingRow.Choice, selector: RestartableMarqueeButtonWidget) {
        dropdown.toggle(
            key = row,
            anchor = selector,
            options = row.options.map { DropdownOption(label = it) },
            selectedIndex = row.current(),
        ) { index -> row.select(index) }
    }

    /**
     * 選擇器的提示：說明與全部選項。不能調整的列在其他選項上寫出原因。
     *
     * @param row 有選擇器的列。
     * @return 提示文字。
     */
    private fun tooltip(row: HistoryReplaySettingRow.Choice): Component {
        val current = row.current()
        return ControlTooltip.options(
            description = row.description,
            options = row.options.mapIndexed { index, option ->
                ControlTooltip.Option(
                    label = option,
                    current = index == current,
                    unavailableReason = row.lockedReason?.takeIf { index != current },
                )
            },
        )
    }

    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        renderScreenBackground(context, mouseX, mouseY, delta)
        renderContentBackground(context)
        ScreenRendering.title(context, font, title, width)
        val layout = layout
        subtitle?.let { context.drawCenteredString(font, it, width / 2, layout.headerTop, SUBTITLE_COLOR) }
        var truncatedLabel: Component? = null
        rows.forEachIndexed { index, row ->
            val visibleIndex = index - scroll.index
            if (visibleIndex !in 0 until layout.visibleFieldCount) return@forEachIndexed
            val rowTop = layout.fieldRowTop(visibleIndex)
            val heading = row is HistoryReplaySettingRow.Heading
            if (!heading) layout.fieldStripe(visibleIndex).renderIfStriped(context, index)
            val color = when {
                heading -> ScreenRendering.SECTION_TEXT_COLOR
                (row as? HistoryReplaySettingRow.Choice)?.lockedReason != null -> LOCKED_COLOR
                else -> LABEL_COLOR
            }
            // 選項列比段落標題縮排一點，與對局摘要相同。
            val inset = if (heading) 0 else ROW_INSET
            val labelWidth = (if (heading) layout.contentWidth else layout.labelWidth) - inset
            ScreenRendering.label(context, font, row.label, layout.contentLeft + inset, layout.fieldLabelY(rowTop), labelWidth, mouseX, mouseY, color)
                ?.let { truncatedLabel = it }
        }
        selectors.forEach { (row, selector) ->
            selector.message = row.options[row.current()]
            selector.active = row.lockedReason == null
            selector.tooltip = Tooltip.create(tooltip(row))
        }
        resetButton?.active = !isDefault
        VerticalScrollbar.render(context, layout.scrollbarLeft, rowScrolling.scrollbar())
        renderWidgets(context, dropdown.pointer(mouseX), dropdown.pointer(mouseY), delta)
        truncatedLabel?.takeUnless { dropdown.isOpen }?.let { context.renderTooltip(font, it, mouseX, mouseY) }
        dropdown.render(context, font, height, mouseX, mouseY)
    }

    /** 清單展開時在清單內捲動，否則逐列捲動欄位。 */
    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean = rowScrolling.mouseScrolled(font, height, mouseY, amount) || super.mouseWheelScrolled(mouseX, mouseY, amount)

    override fun mouseButtonPressed(mouseX: Double, mouseY: Double, button: Int): Boolean = rowScrolling.mouseClicked(font, height, mouseX, mouseY, button) || super.mouseButtonPressed(mouseX, mouseY, button)

    /** 清單展開時不將拖曳傳遞至背景控制項。拖曳捲軸時逐列捲動。 */
    override fun mouseButtonDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean = rowScrolling.mouseDragged(button, mouseY) || super.mouseButtonDragged(mouseX, mouseY, button, deltaX, deltaY)

    /** 清單展開時不將放開滑鼠事件傳遞至背景控制項。放開左鍵時結束拖曳。 */
    override fun mouseButtonReleased(mouseX: Double, mouseY: Double, button: Int): Boolean = rowScrolling.mouseReleased(button) || super.mouseButtonReleased(mouseX, mouseY, button)

    /** 下拉清單展開時不讓底層元件排入提示框。 */
    override fun setTooltipForNextRenderPass(lines: List<FormattedCharSequence>, positioner: ClientTooltipPositioner, focused: Boolean) {
        if (!dropdown.isOpen) super.setTooltipForNextRenderPass(lines, positioner, focused)
    }

    override fun keyboardKeyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (dropdown.keyPressed(font, height, keyCode)) return true
        if (keyCode == InputConstants.KEY_ESCAPE) {
            onClose()
            return true
        }
        return super.keyboardKeyPressed(keyCode, scanCode, modifiers)
    }

    override fun isPauseScreen(): Boolean = false

    /** 完成或按 Esc 時回到回放畫面。 */
    override fun onClose() {
        session.backToReplay(replay)
    }

    override fun removed() {
        session.removed(this)
        super.removed()
    }

    /** 版面與顏色。 */
    private companion object {
        /** 選項列名稱相對段落標題的縮排。 */
        const val ROW_INSET = 6

        /** 標題下目前視角那一行的高度。 */
        const val HEADER_HEIGHT = 14

        /** 目前視角文字的顏色。 */
        const val SUBTITLE_COLOR = 0xAAAAAA

        /** 列名稱的顏色。 */
        const val LABEL_COLOR = 0xFFFFFF

        /** 固定隱藏的列名稱顏色。 */
        const val LOCKED_COLOR = 0xAAAAAA
    }
}
