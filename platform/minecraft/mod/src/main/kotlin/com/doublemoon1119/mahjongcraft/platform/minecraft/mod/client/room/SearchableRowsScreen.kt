package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollbarLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.tickCursor
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * 可搜尋的玩家清單：上方是搜尋欄，中間是附有一個按鈕的玩家列，下方是按鈕列。
 *
 * - 只建立看得見的列。清單更新時只重建各列的按鈕，搜尋欄保留焦點與游標。
 * - 重新配置畫面時保留搜尋文字與捲動位置。改變搜尋文字時回到頂端。
 *
 * @param T 一列代表的玩家。
 * @param title 畫面標題。
 * @property parent 關閉後返回的畫面。
 * @property searchHint 搜尋欄的提示。
 * @property maximumSearchLength 搜尋文字的長度上限。
 * @property leaveKey 右下角離開按鈕的語言鍵。
 */
internal abstract class SearchableRowsScreen<T>(
    title: Component,
    private val parent: Screen,
    private val searchHint: Component,
    private val maximumSearchLength: Int,
    private val leaveKey: String = MinecraftRoomScreenKeys.DONE,
) : MahjongScreen(title) {
    /** 清單的捲動狀態。 */
    private val scroll = ScrollState()

    /** 搜尋文字。 */
    protected var query: String = ""
        private set

    /** 符合搜尋文字的玩家。 */
    protected var items: List<T> = emptyList()
        private set

    /** 可見列的按鈕。 */
    private val rowButtons = mutableListOf<Button>()

    /** 搜尋欄。 */
    private lateinit var search: EditBox

    /** 內容寬度、底部按鈕列與捲軸位置沿用設定頁版面。 */
    private val frame: FormScreenLayout
        get() = FormScreenLayout(windowWidth = width, windowHeight = height, hasPageSwitch = false, hasRuleRow = false, hasTabs = false)

    /** 清單寬度，與設定頁內容同寬。 */
    protected val listWidth: Int get() = frame.contentWidth

    /** 清單左界。 */
    protected val left: Int get() = frame.contentLeft

    /** 清單上界，位於搜尋欄下方。 */
    private val top: Int get() = SEARCH_Y + FormScreenLayout.BUTTON_HEIGHT + SEARCH_GAP

    /** 清單下界，在底部按鈕列上方。 */
    private val bottom: Int get() = frame.fieldsBottom.coerceAtLeast(top)

    /** 能完整放進可用高度的列數。 */
    private val rows: Int get() = (bottom - top) / ROW_HEIGHT

    /** 捲動輸入與繪製共用的幾何。 */
    private val scrollbar: ScrollbarLayout
        get() = ScrollbarLayout(top, bottom, items.size, rows, scroll.index, minOf(VerticalScrollbar.MINIMUM_THUMB_HEIGHT, (bottom - top).coerceAtLeast(0)))

    /**
     * 取得目前的資料並列出符合 [query] 的玩家。每次重建可見列時呼叫。
     *
     * @return 依顯示順序排列的玩家。
     */
    protected abstract fun loadItems(): List<T>

    /**
     * 建立一列的按鈕。
     *
     * @param item 這一列的玩家。
     * @param rowTop 列的上界。
     * @return 按鈕。
     */
    protected abstract fun createRowButton(item: T, rowTop: Int): Button

    /**
     * 清單沒有任何一列時的說明。
     *
     * @return 說明文字的語言鍵。
     */
    protected abstract fun emptyTextKey(): String

    /**
     * 在底部按鈕列加入離開以外的按鈕。
     *
     * @param frame 畫面版面。
     */
    protected open fun addFooterButtons(frame: FormScreenLayout) = Unit

    final override fun init() {
        search = EditBox(font, left + 1, SEARCH_Y + 1, listWidth - 2, FormScreenLayout.BUTTON_HEIGHT - 2, searchHint)
        search.setMaxLength(maximumSearchLength)
        search.setValue(query)
        search.setHint(searchHint)
        search.setResponder {
            query = it
            scroll.reset()
            refreshRows()
        }
        addRenderableWidget(search)
        addFooterButtons(frame)
        val footer = frame.footer(buttonCount = FOOTER_SLOTS)
        addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(leaveKey)) { onClose() }
                .dimensions(footer.buttonX(FOOTER_SLOTS - 1), frame.footerY, footer.buttonWidth(FOOTER_SLOTS - 1), FormScreenLayout.BUTTON_HEIGHT).build(),
        )
        refreshRows()
    }

    /**
     * 在搜尋欄輸入文字，取代原本的內容。
     *
     * @param text 搜尋文字。
     */
    protected fun enterSearch(text: String) = search.setValue(text)

    /** 重新取得資料並重建可見列，保留搜尋焦點。 */
    protected open fun refreshRows() {
        rowButtons.forEach(::removeWidget)
        rowButtons.clear()
        items = loadItems()
        scroll.clamp((items.size - rows).coerceAtLeast(0))
        forEachVisibleRow { item, rowTop -> rowButtons += addRenderableWidget(createRowButton(item, rowTop)) }
    }

    /**
     * 依序處理目前捲動位置看得到的各列。
     *
     * @param action 處理方式，參數為這一列的玩家與列的上界。
     */
    protected fun forEachVisibleRow(action: (T, Int) -> Unit) {
        items.drop(scroll.index).take(rows).forEachIndexed { index, item -> action(item, top + index * ROW_HEIGHT) }
    }

    /** 更新搜尋欄的游標。 */
    override fun tick() {
        search.tickCursor()
    }

    /**
     * 繪製背景、標題、各列、捲軸與控制項。
     *
     * @param context 繪製上下文。
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @param delta 畫面插值進度。
     * @param renderRow 繪製一列，參數為這一列的玩家與列的上界。
     */
    protected fun renderRows(
        context: GuiCanvas,
        mouseX: Int,
        mouseY: Int,
        delta: Float,
        renderRow: (T, Int) -> Unit,
    ) {
        renderScreenBackground(context, mouseX, mouseY, delta)
        renderContentBackground(context)
        ScreenRendering.title(context, font, title, width)
        forEachVisibleRow(renderRow)
        if (items.isEmpty()) context.drawCenteredString(font, Component.translatable(emptyTextKey()), width / 2, top + EMPTY_TEXT_OFFSET, DETAIL_COLOR)
        val bar = scrollbar
        if (bar.maximumScroll > 0 && rows > 0) VerticalScrollbar.render(context, frame.scrollbarLeft, bar)
        renderWidgets(context, mouseX, mouseY, delta)
    }

    override fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean {
        if (mouseY >= top && mouseY < bottom && scroll.scrollBy(amount, scrollbar.maximumScroll)) {
            refreshRows()
            return true
        }
        return super.mouseWheelScrolled(mouseX, mouseY, amount)
    }

    override fun mouseButtonPressed(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val barLeft = frame.scrollbarLeft
        val overScrollbar = mouseX >= barLeft - FormScreenLayout.SCROLLBAR_HIT_PADDING &&
            mouseX < barLeft + VerticalScrollbar.WIDTH + FormScreenLayout.SCROLLBAR_HIT_PADDING &&
            mouseY >= top &&
            mouseY < bottom
        val handled = scroll.handlePress(
            button = button,
            overScrollbar = rows > 0 && scrollbar.maximumScroll > 0 && overScrollbar,
            mouseY = mouseY,
            layout = scrollbar,
            onScrolled = ::refreshRows,
        )
        return handled || super.mouseButtonPressed(mouseX, mouseY, button)
    }

    override fun mouseButtonDragged(mouseX: Double, mouseY: Double, button: Int, deltaX: Double, deltaY: Double): Boolean {
        val handled = scroll.handleDrag(button = button, mouseY = mouseY, layout = { scrollbar }, onScrolled = ::refreshRows)
        return handled || super.mouseButtonDragged(mouseX, mouseY, button, deltaX, deltaY)
    }

    /** 結束清單的捲軸拖曳。 */
    override fun endPointerDrags() {
        scroll.endDrag()
    }

    override fun mouseButtonReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        scroll.handleRelease(button)
        return super.mouseButtonReleased(mouseX, mouseY, button)
    }

    override fun onClose() {
        gameClient?.setScreen(parent)
    }

    override fun isPauseScreen(): Boolean = false

    /** 各種清單共用的尺寸與顏色。 */
    protected companion object {
        /** 搜尋欄的上界。 */
        private const val SEARCH_Y: Int = FormScreenLayout.TITLE_BOTTOM

        /** 搜尋欄與清單之間的距離。 */
        private const val SEARCH_GAP: Int = 6

        /** 清單沒有玩家時，說明文字與清單上界的距離。 */
        private const val EMPTY_TEXT_OFFSET: Int = 16

        /** 相鄰兩列上界之間的距離。 */
        const val ROW_HEIGHT: Int = RoomExcludedParticipantRowLayout.ROW_HEIGHT

        /** 兩列底色之間的空隙。 */
        const val ROW_GAP: Int = 4

        /** 頭像與列左緣的距離。 */
        const val FACE_LEFT: Int = 4

        /** 文字與列左緣的距離。 */
        const val TEXT_LEFT: Int = 36

        /** 底部按鈕列的格數。離開固定在最右一格。 */
        const val FOOTER_SLOTS: Int = 4

        /** 名稱的顏色。 */
        const val NAME_COLOR: Int = 0xFFFFFF

        /** 名稱下方文字與說明的顏色。 */
        const val DETAIL_COLOR: Int = 0xA0A0A0
    }
}
