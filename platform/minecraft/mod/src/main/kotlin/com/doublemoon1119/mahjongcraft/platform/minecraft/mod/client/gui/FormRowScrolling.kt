package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollbarLayout
import net.minecraft.client.gui.Font

/**
 * [FormScreenLayout] 表單逐列捲動欄位的滑鼠處理，表單上有一個下拉清單。
 *
 * - 下拉清單展開時，滾輪與點擊先交給清單；拖曳與放開不傳到背景控制項。
 * - 滾輪只在欄位區內逐列捲動，按住捲軸時依游標位置捲動。
 * - 每次捲動後收起下拉清單並重新擺放各列。
 *
 * @property scroll 欄位的捲動位置。
 * @property dropdown 表單上的下拉清單。
 * @property layout 取得目前版面的函式。
 * @property rowCount 取得目前列數的函式。
 * @property placeRows 依捲動位置重新擺放各列的函式。
 */
internal class FormRowScrolling(
    private val scroll: ScrollState,
    private val dropdown: DropdownOverlay,
    private val layout: () -> FormScreenLayout,
    private val rowCount: () -> Int,
    private val placeRows: () -> Unit,
) {
    /**
     * 最後一列貼齊欄位區底部時的捲動位置。
     *
     * @return 最大捲動位置。一列也放不下時為 0。
     */
    fun maximumScroll(): Int {
        val layout = layout()
        return if (layout.visibleFieldCount == 0) 0 else (rowCount() - layout.visibleFieldCount).coerceAtLeast(0)
    }

    /**
     * 目前的捲軸幾何。
     *
     * @return 依列數與捲動位置算出的捲軸。
     */
    fun scrollbar(): ScrollbarLayout = layout().scrollbar(fieldCount = rowCount(), scrollIndex = scroll.index)

    /**
     * 處理滾輪：清單展開時在清單內捲動，否則在欄位區內逐列捲動。
     *
     * @param font 量測清單文字的字型。
     * @param windowHeight 畫面高度。
     * @param mouseY 游標垂直位置。
     * @param amount 滾輪捲動量。
     * @return 已處理時為 true；游標不在欄位區時為 false，交給畫面處理。
     */
    fun mouseScrolled(font: Font, windowHeight: Int, mouseY: Double, amount: Double): Boolean {
        if (dropdown.mouseScrolled(font, windowHeight, amount)) return true
        val layout = layout()
        if (mouseY < layout.fieldsTop || mouseY >= layout.fieldsBottom || amount == 0.0) return false
        if (scroll.scrollBy(amount, maximumScroll())) scrolled()
        return true
    }

    /**
     * 處理點擊：先交給下拉清單，再處理按下捲軸。
     *
     * @param font 量測清單文字的字型。
     * @param windowHeight 畫面高度。
     * @param mouseX 游標水平位置。
     * @param mouseY 游標垂直位置。
     * @param button 滑鼠按鈕。
     * @return 已處理時為 true。
     */
    fun mouseClicked(font: Font, windowHeight: Int, mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (dropdown.mouseClicked(font, windowHeight, mouseX, mouseY, button)) return true
        val scrollbar = scrollbar()
        return scroll.handlePress(button, scrollbar.maximumScroll > 0 && layout().isOverScrollbar(mouseX, mouseY), mouseY, scrollbar, ::scrolled)
    }

    /**
     * 處理拖曳：清單展開時吃掉拖曳，拖曳捲軸時逐列捲動。
     *
     * @param button 滑鼠按鈕。
     * @param mouseY 游標垂直位置。
     * @return 已處理時為 true。
     */
    fun mouseDragged(button: Int, mouseY: Double): Boolean = dropdown.isOpen || scroll.handleDrag(button, mouseY, ::scrollbar, ::scrolled)

    /**
     * 處理放開：清單展開時吃掉放開，放開左鍵時結束拖曳。
     *
     * @param button 滑鼠按鈕。
     * @return 已處理時為 true。
     */
    fun mouseReleased(button: Int): Boolean = dropdown.isOpen || scroll.handleRelease(button)

    /** 捲動後收起清單並重新擺放各列。 */
    private fun scrolled() {
        dropdown.close()
        placeRows()
    }
}
