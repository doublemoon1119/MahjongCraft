package com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsBadgeDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.StatisticsWinDisplayDefinition

/** 擴充登記玩家統計項目、和牌與徽章的顯示時取得的登記介面。查詢與凍結由 MahjongCraft 進行。 */
interface PlayerStatisticsItemDisplayRegistrar {
    /** 目前已登記項目 ID 的快照。 */
    val registrationKeys: Set<String>

    /** registry 是否已凍結。 */
    val isFrozen: Boolean

    /**
     * 登記一個項目的顯示。凍結後或 ID 重複時拒絕。
     *
     * @param definition 項目 ID 與顯示。
     */
    fun register(definition: PlayerStatisticsItemDisplayDefinition)

    /**
     * 登記一個規則的和牌使用的文字。凍結後或規則重複時拒絕。沒有登記的規則使用中立的標題，並且只顯示得分。
     *
     * @param definition 規則模組 ID 與文字。
     */
    fun registerWin(definition: StatisticsWinDisplayDefinition)

    /**
     * 登記一個規則的進度分頁，其中的進度顯示為徽章。凍結後或規則重複時拒絕。沒有登記的規則只顯示不分規則的徽章。
     *
     * @param definition 規則模組 ID 與進度分頁。
     */
    fun registerBadges(definition: StatisticsBadgeDisplayDefinition)
}
