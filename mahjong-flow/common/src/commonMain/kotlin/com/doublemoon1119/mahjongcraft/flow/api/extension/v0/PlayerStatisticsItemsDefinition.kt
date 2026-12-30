package com.doublemoon1119.mahjongcraft.flow.api.extension.v0

/**
 * 一個規則模組的玩家統計登記定義。沒有登記定義的規則以得分比較和牌的大小，也不累計和牌條目。
 *
 * @property ruleModuleId 完整規則模組識別碼。
 * @property items 這個規則的項目，依顯示順序排列。
 * @property winPatterns 累計次數的和牌條目，例如日麻的役種。不累計時為 null。
 * @property winSize 和牌的大小，用來選出最大的和牌。預設為得分。判斷失敗時那次和牌改用得分。
 */
data class PlayerStatisticsItemsDefinition(
    val ruleModuleId: String,
    val items: List<PlayerStatisticsItem> = emptyList(),
    val winPatterns: StatisticsWinPatterns? = null,
    val winSize: (StatisticsWin) -> Int = StatisticsWin::points,
)
