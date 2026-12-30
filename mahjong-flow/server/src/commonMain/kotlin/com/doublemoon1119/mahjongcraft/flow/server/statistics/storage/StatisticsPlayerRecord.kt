package com.doublemoon1119.mahjongcraft.flow.server.statistics.storage

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility

/**
 * 對局數據中一位玩家的公開設定與資料狀態。
 *
 * @property visibility 玩家選擇的公開範圍。還沒選擇過時為 null。
 * @property hasMatches 是否有已經列入的對局。
 */
data class StatisticsPlayerRecord(
    val visibility: PlayerStatisticsVisibility?,
    val hasMatches: Boolean,
)
