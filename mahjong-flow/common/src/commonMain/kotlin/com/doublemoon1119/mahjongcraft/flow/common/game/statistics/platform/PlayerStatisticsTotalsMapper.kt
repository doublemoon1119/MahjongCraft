package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsItemTotal
import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 將一位玩家在一個規則的全部對局數據轉為提供給擴充的累計。
 *
 * @param playerId 玩家 UUID。
 * @param ruleModuleId 規則模組的 namespaced ID。
 * @return 累計對局數據。
 */
@MahjongCraftPlatformApi
fun PlayerStatistics.toTotals(playerId: Uuid, ruleModuleId: String): PlayerStatisticsTotals = PlayerStatisticsTotals.create(
    playerId = playerId,
    ruleModuleId = ruleModuleId,
    roundCount = roundCount,
    wonRoundCount = wonRoundCount,
    selfDrawnRoundCount = selfDrawnRoundCount,
    dealtInRoundCount = dealtInRoundCount,
    matchCountByRank = matchCountByRank,
    patternCounts = patternCounts,
    items = items.mapValues { (_, count) -> PlayerStatisticsItemTotal.create(total = count.total, base = count.base) },
)
