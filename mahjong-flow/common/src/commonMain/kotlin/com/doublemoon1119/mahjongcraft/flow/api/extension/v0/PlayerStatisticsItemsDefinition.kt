package com.doublemoon1119.mahjongcraft.flow.api.extension.v0

/**
 * 一個規則模組的玩家統計項目登記定義。
 *
 * @property ruleModuleId 完整規則模組識別碼。
 * @property items 這個規則的項目，依顯示順序排列。
 */
data class PlayerStatisticsItemsDefinition(
    val ruleModuleId: String,
    val items: List<PlayerStatisticsItem>,
)
