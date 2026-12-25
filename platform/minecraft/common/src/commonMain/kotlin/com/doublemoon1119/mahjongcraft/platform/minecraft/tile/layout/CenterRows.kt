package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

/** 桌子中央的牌與物件分排的方式。 */
internal object CenterRows {
    /** 每排最多幾個。 */
    const val MAX_PER_ROW: Int = 3

    /**
     * 將依序排列的 [count] 個東西分排，每排最多 [MAX_PER_ROW] 個，前面的排不比後面的少。
     *
     * @param count 總數。
     * @return 每一排包含的零基底順序。沒有東西時為空。
     */
    fun of(count: Int): List<IntRange> {
        if (count == 0) return emptyList()
        val rows = (count + MAX_PER_ROW - 1) / MAX_PER_ROW
        var next = 0
        return List(rows) { row ->
            val size = (count - next + rows - row - 1) / (rows - row)
            (next until next + size).also { next += size }
        }
    }
}
