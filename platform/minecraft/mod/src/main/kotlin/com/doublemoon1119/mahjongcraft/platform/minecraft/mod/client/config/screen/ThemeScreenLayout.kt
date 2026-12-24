package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.PixelScrollViewport

/**
 * 主題畫面的版面。內容排成單欄，由上往下捲動，標題與底部按鈕固定不動。
 *
 * - 名稱以 `Y` 結尾的位置是相對於內容頂端的座標，還沒有套用捲動。
 * - 純資料，不依賴任何 Minecraft 型別。文字行數由呼叫端量好傳入。
 *
 * @property frame 與設定類畫面共用的外框版面。
 * @property descriptionLines 主題說明的行數。
 * @property warningLines 資源包覆蓋提醒的行數。沒有提醒時為 0。
 * @property packDescriptionLines 其他資源包說明的行數。
 */
internal data class ThemeScreenLayout(
    val frame: FormScreenLayout,
    val descriptionLines: Int,
    val warningLines: Int,
    val packDescriptionLines: Int,
) : PixelScrollViewport {
    override val contentTop: Int get() = frame.fieldsTop

    override val contentHeight: Int get() = (frame.fieldsBottom - frame.fieldsTop).coerceAtLeast(0)

    /** 內容區下界（不含）。 */
    val contentBottom: Int get() = contentTop + contentHeight

    /** 選擇器寬度。 */
    val selectorWidth: Int get() = frame.contentWidth.coerceAtMost(SELECTOR_WIDTH)

    /** 選擇器左界，水平置中。 */
    val selectorLeft: Int get() = frame.contentLeft + (frame.contentWidth - selectorWidth) / 2

    /** 開啟資源包頁面按鈕的寬度。 */
    val packButtonWidth: Int get() = frame.contentWidth.coerceAtMost(PACK_BUTTON_WIDTH)

    /** 主題說明。 */
    val descriptionY: Int = HEADING_Y + HEADING_HEIGHT

    /** 主題選擇器。 */
    val selectorY: Int = descriptionY + descriptionLines * LINE_HEIGHT + GAP

    /** 資源包覆蓋提醒。 */
    val warningY: Int = selectorY + FormScreenLayout.BUTTON_HEIGHT + GAP

    /** 其他資源包一段的標題。 */
    val packHeadingY: Int = warningY + warningLines * LINE_HEIGHT + SECTION_GAP

    /** 其他資源包一段的說明。 */
    val packDescriptionY: Int = packHeadingY + HEADING_HEIGHT

    /** 開啟資源包頁面按鈕。 */
    val packButtonY: Int = packDescriptionY + packDescriptionLines * LINE_HEIGHT + GAP

    /** 內容總高度。 */
    val totalHeight: Int = packButtonY + FormScreenLayout.BUTTON_HEIGHT + GAP

    /**
     * 判斷位置是否在內容區內。
     *
     * @param x 水平位置。
     * @param y 垂直位置。
     * @return 在內容區內時為 true。
     */
    fun inContent(x: Double, y: Double): Boolean = x >= frame.contentLeft && x < frame.contentRight && y >= contentTop && y < contentBottom

    /** 尺寸與間距。 */
    internal companion object {
        /** 第一段的標題與內容頂端的距離。 */
        const val HEADING_Y: Int = 4

        /** 文字行高。 */
        const val LINE_HEIGHT: Int = 10

        /** 段落標題到下方說明的距離。 */
        const val HEADING_HEIGHT: Int = 14

        /** 元件之間的間距。 */
        const val GAP: Int = 6

        /** 段落之間的間距。 */
        const val SECTION_GAP: Int = 10

        /** 選擇器的寬度上限。 */
        const val SELECTOR_WIDTH: Int = 180

        /** 開啟資源包頁面按鈕的寬度上限。 */
        const val PACK_BUTTON_WIDTH: Int = 150
    }
}
