package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.PlayerStatisticsItemDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0.PlayerStatisticsItemDisplay

/** 玩家統計項目的凍結式 Minecraft 顯示 registry。擴充只透過 [PlayerStatisticsItemDisplayRegistrar] 登記。 */
interface PlayerStatisticsItemDisplayRegistry : PlayerStatisticsItemDisplayRegistrar {
    /**
     * 查詢一個項目的顯示。
     *
     * @param id 項目 ID。
     * @return 已登記的顯示。沒有登記的項目不顯示，為 null。
     */
    fun find(id: String): PlayerStatisticsItemDisplay?

    /** 凍結 registry，禁止後續登記。 */
    fun freeze()
}
