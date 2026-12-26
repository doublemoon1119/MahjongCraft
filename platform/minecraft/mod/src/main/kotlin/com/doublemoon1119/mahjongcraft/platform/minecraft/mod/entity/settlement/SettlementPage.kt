package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

/**
 * 結算面板的一頁，例如一位贏家的詳情或分數排行。時間都從面板開始起算。
 *
 * @property index 第幾頁，從 0 開始。
 * @property startTick 這一頁開始出現的 tick。
 * @property fadeOutTick 這一頁開始淡出的 tick，提早換頁時從這裡接著播放。
 */
data class SettlementPage(val index: Int, val startTick: Long, val fadeOutTick: Long) {
    /**
     * 這一刻點擊空白處算不算看完。剛出現的 [CLICK_GUARD_TICKS] 之內不算，避免換頁時誤點；開始淡出後也不算。
     *
     * @param elapsed 面板開始後經過的 tick。
     * @return 算看完時為 true。
     */
    fun acceptsClick(elapsed: Double): Boolean = elapsed >= startTick + CLICK_GUARD_TICKS && elapsed < fadeOutTick

    companion object {
        /** 每一頁剛出現多久之內的點擊不算。 */
        const val CLICK_GUARD_TICKS: Long = 10L

        /**
         * 這一刻顯示的頁，包含正在淡出的。
         *
         * @param pages 依時間排列的每一頁。
         * @param elapsed 面板開始後經過的 tick。
         * @return 顯示的頁。第一頁還沒出現時為 null。
         */
        fun shownAt(pages: List<SettlementPage>, elapsed: Double): SettlementPage? = pages.lastOrNull { elapsed >= it.startTick }
    }
}
