package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

/** 接收 [PlayerStatisticsQueries.readPlayer] 的結果。 */
fun interface StatisticsPlayerCallback {
    /**
     * 處理查詢結果。
     *
     * @param player 玩家的公開設定。沒有打完過對局的玩家也有結果。無法讀取對局數據時為 `null`。
     */
    fun onPlayer(player: StatisticsPlayer?)
}
