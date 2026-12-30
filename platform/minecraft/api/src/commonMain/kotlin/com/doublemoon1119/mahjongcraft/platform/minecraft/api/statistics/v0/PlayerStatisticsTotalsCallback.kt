package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals

/** 接收 [PlayerStatisticsQueries.readTotals] 的結果。 */
fun interface PlayerStatisticsTotalsCallback {
    /**
     * 處理查詢結果。
     *
     * @param totals 玩家在每個打過的規則的累計，最近打過的規則在前。沒有打完過任何對局時為空清單，無法讀取對局數據時為 `null`。
     */
    fun onTotals(totals: List<PlayerStatisticsTotals>?)
}
