package com.doublemoon1119.mahjongcraft.platform.minecraft.table.status

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine

/**
 * 面板中央依右鍵輪流顯示的頁面。
 *
 * - 桌子中央有物件時，第一頁讓出中央給物件，不顯示文字。
 * - 其他頁每頁最多 [LINES_PER_PAGE] 行文字。
 * - 剩餘張數（[BuiltInRoundInfoLineKeys.WALL_REMAINING]）固定顯示在每個文字頁的下方，不算在行數內。
 *
 * @property pages 依順序排列的頁面，至少一頁。
 * @property remainingCount 剩餘張數。規則沒有提供時為 null。
 */
data class TableStatusPages(
    val pages: List<Page>,
    val remainingCount: Int?,
) {
    /** 中央的一頁。 */
    sealed interface Page {
        /** 讓出中央，顯示放在桌子中央的牌與物件。 */
        data object Objects : Page

        /**
         * 顯示文字。
         *
         * @property lines 這一頁的文字行。
         */
        data class Text(val lines: List<RoundInfoLine>) : Page
    }

    /**
     * 右鍵第 [index] 次之後顯示的頁面，翻完後回到第一頁。
     *
     * @param index 從 0 開始的次數。
     * @return 要顯示的頁面。
     */
    fun pageAt(index: Int): Page = pages[index.mod(pages.size)]

    /** 分頁方式。 */
    companion object {
        /** 每個文字頁最多的行數。 */
        const val LINES_PER_PAGE: Int = 2

        /**
         * 將面板文字行分頁。
         *
         * @param lines 規則提供的文字行。
         * @param hasObjects 桌子中央是否有牌或物件。
         * @return 分好的頁面。
         */
        fun of(lines: List<RoundInfoLine>, hasObjects: Boolean): TableStatusPages {
            val remaining = lines.firstNotNullOfOrNull { line ->
                line.takeIf { it.key == BuiltInRoundInfoLineKeys.WALL_REMAINING }?.args?.singleOrNull() as? RoundInfoArgument.Number
            }
            val texts = lines.filterNot { remaining != null && it.key == BuiltInRoundInfoLineKeys.WALL_REMAINING }
            val textPages = texts.chunked(LINES_PER_PAGE).map(Page::Text).ifEmpty { listOf(Page.Text(emptyList())) }
            return TableStatusPages(
                pages = if (hasObjects) listOf(Page.Objects) + textPages else textPages,
                remainingCount = remaining?.value,
            )
        }
    }
}
