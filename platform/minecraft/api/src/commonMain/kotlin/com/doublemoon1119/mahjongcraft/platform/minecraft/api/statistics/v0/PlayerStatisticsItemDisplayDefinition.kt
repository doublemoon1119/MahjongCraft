package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

/**
 * 將玩家統計項目 ID 綁定到名稱與數值格式。
 *
 * @property id 規則登記項目時使用的完整 namespaced ID。
 * @property display 名稱與數值格式。
 */
data class PlayerStatisticsItemDisplayDefinition(
    val id: String,
    val display: PlayerStatisticsItemDisplay,
)
