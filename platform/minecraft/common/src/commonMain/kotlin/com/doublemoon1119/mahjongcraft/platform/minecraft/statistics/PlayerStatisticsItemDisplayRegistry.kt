package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.PlayerStatisticsItemDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsWinDisplayDefinition

/** 玩家統計項目的凍結式 Minecraft 顯示 registry。擴充只透過 [PlayerStatisticsItemDisplayRegistrar] 登記。 */
interface PlayerStatisticsItemDisplayRegistry : PlayerStatisticsItemDisplayRegistrar {
    /**
     * 查詢一個項目的顯示。
     *
     * @param id 項目 ID。
     * @return 已登記的顯示。沒有登記的項目不顯示，為 null。
     */
    fun find(id: String): PlayerStatisticsItemDisplay?

    /**
     * 查詢一個規則的和牌使用的文字。
     *
     * @param ruleModuleId 規則模組 ID。
     * @return 登記的文字。沒有登記時為 null。
     */
    fun findWin(ruleModuleId: String): StatisticsWinDisplayDefinition?

    /**
     * 查詢一個規則的進度分頁。
     *
     * @param ruleModuleId 規則模組 ID。
     * @return 分頁最上層進度的識別碼。沒有登記時為 null。
     */
    fun findBadgeRoot(ruleModuleId: String): String?

    /** 凍結 registry，禁止後續登記。 */
    fun freeze()
}
