package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import kotlin.uuid.Uuid

/**
 * [StatisticsAchievementGateway] 的 Minecraft 實作。
 *
 * @property serverHolder 取得目前伺服器與在線玩家。
 */
class AdvancementStatisticsAchievementGateway(
    private val serverHolder: ServerHolder,
) : StatisticsAchievementGateway {
    override fun check(playerId: Uuid, totals: List<PlayerStatisticsTotals>) {
        serverHolder.findPlayer(playerId)?.let { ModAchievements.playerStatisticsCriterion.trigger(it, totals) }
    }
}
