package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import kotlin.uuid.Uuid

/** 以累計的對局數據檢查 Minecraft 進度。 */
fun interface StatisticsAchievementGateway {
    /**
     * 為在線玩家觸發依對局數據判定的進度條件。玩家不在線時不做任何事，下次加入時再檢查。
     *
     * 必須在伺服器主執行緒呼叫。
     *
     * @param playerId 玩家 UUID。
     * @param totals 玩家在各規則的累計對局數據。
     */
    fun check(playerId: Uuid, totals: List<PlayerStatisticsTotals>)
}
