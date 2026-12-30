package com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplayDefinition

/** 擴充登記玩家統計項目的顯示時取得的登記介面。查詢與凍結由 MahjongCraft 進行。 */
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
}
