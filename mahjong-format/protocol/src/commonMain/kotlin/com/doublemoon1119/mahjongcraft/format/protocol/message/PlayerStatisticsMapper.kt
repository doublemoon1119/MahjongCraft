package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemCount
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemKind
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsHumanFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWonHand
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDto
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 將對局數據轉為線路內容。
 *
 * @param itemKinds 規則登記的統計項目與累計方式，依顯示順序排列。沒有列出的項目與不顯示的和牌次數不傳送。
 * @param patternFieldId 列出和牌條目的詳情欄位 ID。這個規則不累計和牌條目時為 null。
 * @param registries 牌面特徵的網路轉換。
 * @return 線路內容。
 */
@MahjongCraftPlatformApi
fun PlayerStatistics.toDto(
    itemKinds: Map<String, PlayerStatisticsItemKind>,
    patternFieldId: String?,
    registries: NetworkDtoConverter,
): PlayerStatisticsDto = PlayerStatisticsDto(
    roundCount = roundCount,
    wonRoundCount = wonRoundCount,
    selfDrawnRoundCount = selfDrawnRoundCount,
    dealtInRoundCount = dealtInRoundCount,
    playerCount = playerCount,
    matchCountByRank = matchCountByRank,
    recentRanks = recentRanks,
    items = itemKinds.filterValues { it != PlayerStatisticsItemKind.WIN_COUNT }.map { (itemId, kind) ->
        val count = items[itemId]
        PlayerStatisticsItemDto(itemId = itemId, isShare = kind != PlayerStatisticsItemKind.WIN_AVERAGE, total = count?.total ?: 0L, base = count?.base ?: 0L)
    },
    patternFieldId = patternFieldId,
    patternCounts = patternCounts,
    recentLargestWin = recentLargestWin?.toDto(registries),
)

/** 將最大的和牌轉為線路內容。 */
private fun StatisticsWonHand.toDto(registries: NetworkDtoConverter): StatisticsWonHandDto = StatisticsWonHandDto(
    points = points,
    standingTiles = standingTiles.map { it.toDto(registries) },
    winningTile = winningTile?.toDto(registries),
    melds = melds.map { meld -> StatisticsWonHandDto.Meld(tiles = meld.tiles.map { it.toDto(registries) }, faceDownIndexes = meld.faceDownIndexes) },
    detailFields = detailFields.map { HistoryWinDetailFieldDto(id = it.id, value = it.value.toDto(registries)) },
)

/** 將和牌詳情的值轉為線路內容。 */
private fun WinSettlementDetailValue.toDto(registries: NetworkDtoConverter): HistoryWinDetailValueDto = when (this) {
    is WinSettlementDetailValue.Quantities -> HistoryWinDetailValueDto.Quantities(quantities.map { it.toDto() })
    is WinSettlementDetailValue.Entries -> HistoryWinDetailValueDto.Entries(
        entries = entries.map { entry ->
            HistoryWinDetailValueDto.Entries.EntryDto(
                id = entry.id,
                quantity = entry.quantity?.toDto(),
                nameQuantity = entry.nameQuantity?.toDto(),
                appliesToSomePayersOnly = entry.appliesToSomePayersOnly,
            )
        },
    )
    is WinSettlementDetailValue.TileFaces -> HistoryWinDetailValueDto.TileFaces(faces.map { it.toDto(registries) })
}

/**
 * 將線路內容還原為對局數據，用來計算比例。最大的和牌只供顯示，不還原。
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
    patternCounts = patternCounts,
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
