package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

/**
 * 一個規則的進度分頁。玩家在這個分頁取得的挑戰與目標類進度，會在對局數據畫面顯示為這個規則的徽章。
 *
 * 多個規則可以使用同一個分頁，例如四人與三人日麻。
 *
 * @property ruleModuleId 完整規則模組識別碼。
 * @property rootAdvancementId 分頁最上層進度的識別碼，例如 `mahjongcraft:riichi/root`。資料包加在這個分頁的進度也包含在內。
 */
data class StatisticsBadgeDisplayDefinition(
    val ruleModuleId: String,
    val rootAdvancementId: String,
)
