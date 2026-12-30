package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

/** 接收 [PlayerStatisticsQueries.readPlayers] 的結果。 */
fun interface StatisticsPlayersCallback {
    /**
     * 處理查詢結果。
     *
     * @param players 打完過對局的全部真人玩家，順序不固定。沒有時為空清單，無法讀取對局數據時為 `null`。
     */
    fun onPlayers(players: List<StatisticsPlayer>?)
}
