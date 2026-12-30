package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import kotlinx.serialization.Serializable

/**
 * 玩家取得的一個徽章，內容來自進度的顯示。
 *
 * @property id 進度的識別碼。
 * @property kind 種類。
 * @property isRuleSpecific 是否屬於查詢的規則。不分規則的徽章為 false。
 * @property title 名稱，為 Minecraft 文字元件的 JSON。
 * @property description 說明，為 Minecraft 文字元件的 JSON。
 * @property icon 圖示物品，為物品的文字格式 NBT。
 * @property earnedAtEpochMillis 取得時間的 UTC 毫秒時間戳。無法得知時為 null。
 */
@Serializable
data class StatisticsBadge(
    val id: String,
    val kind: StatisticsBadgeKind,
    val isRuleSpecific: Boolean,
    val title: String,
    val description: String,
    val icon: String,
    val earnedAtEpochMillis: Long?,
)
