package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemCount
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemKind
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsHumanFilter
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 將對局數據轉為線路內容。
 *
 * @param itemKinds 規則登記的統計項目與累計方式，依顯示順序排列。沒有列出的項目不傳送。
 * @return 線路內容。
 */
@MahjongCraftPlatformApi
fun PlayerStatistics.toDto(itemKinds: Map<String, PlayerStatisticsItemKind>): PlayerStatisticsDto = PlayerStatisticsDto(
    roundCount = roundCount,
    wonRoundCount = wonRoundCount,
    selfDrawnRoundCount = selfDrawnRoundCount,
    dealtInRoundCount = dealtInRoundCount,
    playerCount = playerCount,
    matchCountByRank = matchCountByRank,
    recentRanks = recentRanks,
    items = itemKinds.map { (itemId, kind) ->
        val count = items[itemId]
        PlayerStatisticsItemDto(itemId = itemId, isShare = kind != PlayerStatisticsItemKind.WIN_AVERAGE, total = count?.total ?: 0L, base = count?.base ?: 0L)
    },
)

/**
 * 將線路內容還原為對局數據。
 *
 * @return 對局數據。
 * @throws IllegalArgumentException 次數互相矛盾時拋出。
 */
@MahjongCraftPlatformApi
fun PlayerStatisticsDto.toDomain(): PlayerStatistics = PlayerStatistics(
    roundCount = roundCount,
    wonRoundCount = wonRoundCount,
    selfDrawnRoundCount = selfDrawnRoundCount,
    dealtInRoundCount = dealtInRoundCount,
    playerCount = playerCount,
    matchCountByRank = matchCountByRank,
    recentRanks = recentRanks,
    items = items.filter { it.base > 0L }.associate { it.itemId to PlayerStatisticsItemCount(total = it.total, base = it.base) },
)

/**
 * 將線路篩選轉為查詢條件。
 *
 * @return 查詢條件。
 */
@MahjongCraftPlatformApi
fun StatisticsHumanFilterDto.toDomain(): StatisticsHumanFilter = when (this) {
    StatisticsHumanFilterDto.ALL -> StatisticsHumanFilter.ALL
    StatisticsHumanFilterDto.WITH_OTHER_PLAYERS -> StatisticsHumanFilter.WITH_OTHER_PLAYERS
    StatisticsHumanFilterDto.HUMANS_ONLY -> StatisticsHumanFilter.HUMANS_ONLY
}
