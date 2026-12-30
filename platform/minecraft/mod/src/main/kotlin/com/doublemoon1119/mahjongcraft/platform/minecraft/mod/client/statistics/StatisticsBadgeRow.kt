package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout.Bounds

/**
 * 玩家卡片中徽章的排列。
 *
 * - 收合時只有一列，最多 [COLLAPSED_COUNT] 個，放不下的以最後面的「+N」表示。
 * - 展開後依寬度換行顯示全部，最後面是收合的按鈕。
 *
 * @property left 左界。
 * @property top 上界。
 * @property width 可以使用的寬度。
 * @property count 徽章數。
 * @property expanded 是否展開。
 */
internal data class StatisticsBadgeRow(
    val left: Int,
    val top: Int,
    val width: Int,
    val count: Int,
    val expanded: Boolean,
) {
    /** 每列的徽章數，後面留給「+N」或收合按鈕。 */
    val columns: Int = ((width - TOGGLE_WIDTH) / STEP).coerceAtLeast(1)

    /** 收合時顯示的徽章數。 */
    private val collapsedCount: Int = minOf(COLLAPSED_COUNT, columns, count)

    /** 目前顯示的徽章數。 */
    val shownCount: Int = if (expanded) count else collapsedCount

    /** 沒有顯示的徽章數。 */
    val hiddenCount: Int = count - shownCount

    /** 徽章佔的高度。沒有徽章時為 0。 */
    val height: Int = if (count == 0) 0 else (shownCount - 1) / columns * STEP + SIZE

    /** 「+N」或收合按鈕的範圍。收合時已經顯示全部時為 null。 */
    val toggle: Bounds? = if (count == collapsedCount) null else badge(shownCount - 1).let { Bounds(x = it.right, y = it.y, width = TOGGLE_WIDTH, height = SIZE) }

    /**
     * 一個徽章的範圍。
     *
     * @param index 由左到右、由上到下的順序，從 0 開始。
     * @return 這個徽章的範圍。
     */
    fun badge(index: Int): Bounds = Bounds(x = left + index % columns * STEP, y = top + index / columns * STEP, width = SIZE, height = SIZE)

    /**
     * 指定位置的徽章。
     *
     * @param x 水平座標。
     * @param y 垂直座標。
     * @return 徽章的順序。沒有徽章時為 null。
     */
    fun badgeAt(x: Double, y: Double): Int? = (0 until shownCount).firstOrNull { badge(it).contains(x, y) }

    internal companion object {
        /** 收合時最多顯示的徽章數。 */
        const val COLLAPSED_COUNT: Int = 8

        /** 徽章外框的邊長。 */
        const val SIZE: Int = 26

        /** 相鄰徽章左界的距離。 */
        const val STEP: Int = 28

        /** 「+N」或收合按鈕的寬度。 */
        const val TOGGLE_WIDTH: Int = 24
    }
}
