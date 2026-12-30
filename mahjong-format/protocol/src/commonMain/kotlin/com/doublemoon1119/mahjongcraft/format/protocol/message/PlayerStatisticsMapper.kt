package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsHumanFilter
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 將戰績轉為線路內容。
 *
 * @return 線路內容。
 */
@MahjongCraftPlatformApi
fun PlayerStatistics.toDto(): PlayerStatisticsDto = PlayerStatisticsDto(
    roundCount = roundCount,
    wonRoundCount = wonRoundCount,
    selfDrawnRoundCount = selfDrawnRoundCount,
    dealtInRoundCount = dealtInRoundCount,
    playerCount = playerCount,
    matchCountByRank = matchCountByRank,
    recentRanks = recentRanks,
)

/**
 * 將線路內容還原為戰績。
 *
 * @return 戰績。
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
