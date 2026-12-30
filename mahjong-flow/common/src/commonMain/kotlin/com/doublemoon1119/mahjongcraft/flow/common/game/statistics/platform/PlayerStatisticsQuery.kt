package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 個人戰績的查詢條件。
 *
 * @property ruleModuleId 規則模組的 namespaced ID。各規則分開計算。
 * @property humans 依真人玩家人數的篩選。
 * @property recentMatchLimit 只計算最近結束的幾場。null 時計算全部。
 */
@MahjongCraftPlatformApi
data class PlayerStatisticsQuery(
    val ruleModuleId: String,
    val humans: StatisticsHumanFilter = StatisticsHumanFilter.ALL,
    val recentMatchLimit: Int? = null,
) {
    init {
        require(ruleModuleId.isNotBlank()) { "Statistics rule module ID must not be blank" }
        require(recentMatchLimit == null || recentMatchLimit > 0) { "Recent match limit must be positive" }
    }
}
