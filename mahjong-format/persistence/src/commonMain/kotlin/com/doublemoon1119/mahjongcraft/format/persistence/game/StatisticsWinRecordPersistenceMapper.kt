package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWinRecord
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWonHand
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsWonMeld
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 轉成對局數據的保存資料。玩家由保存的位置識別，不包含在內。
 *
 * @param registry 已登記的投影保存轉換。
 * @return 保存資料。
 */
@MahjongCraftPlatformApi
fun StatisticsWinRecord.toPersistenceDto(registry: ComponentViewPersistenceRegistry): StatisticsWinRecordPersistenceDto = StatisticsWinRecordPersistenceDto(
    patternIds = patternIds.toList(),
    hand = hand.toPersistenceDto(registry),
)

/**
 * 還原一次和牌。
 *
 * @param playerId 和牌的玩家。
 * @param registry 已登記的投影保存轉換。
 * @return 和牌內容。
 */
@MahjongCraftPlatformApi
fun StatisticsWinRecordPersistenceDto.toDomain(playerId: Uuid, registry: ComponentViewPersistenceRegistry): StatisticsWinRecord = StatisticsWinRecord(
    playerId = playerId,
    patternIds = patternIds.toSet(),
    hand = hand.toDomain(registry),
)

/**
 * 轉成對局數據的保存資料。
 *
 * @param registry 已登記的投影保存轉換。
 * @return 保存資料。
 */
@MahjongCraftPlatformApi
fun StatisticsWonHand.toPersistenceDto(registry: ComponentViewPersistenceRegistry): StatisticsWonHandPersistenceDto = StatisticsWonHandPersistenceDto(
    size = size,
    points = points,
    standingTiles = standingTiles.map { it.toPersistenceDto(registry) },
    winningTile = winningTile?.toPersistenceDto(registry),
    melds = melds.map { meld ->
        StatisticsWonHandPersistenceDto.Meld(tiles = meld.tiles.map { it.toPersistenceDto(registry) }, faceDownIndexes = meld.faceDownIndexes.sorted())
    },
    detailFields = detailFields.map { HistoryWinDetailFieldPersistenceDto(it.id, it.value.toPersistenceDto(registry)) },
)

/**
 * 還原和牌的牌面與詳情，不重新計算規則。
 *
 * @param registry 已登記的投影保存轉換。
 * @return 和牌的大小、牌面與詳情。
 */
@MahjongCraftPlatformApi
fun StatisticsWonHandPersistenceDto.toDomain(registry: ComponentViewPersistenceRegistry): StatisticsWonHand = StatisticsWonHand(
    size = size,
    points = points,
    standingTiles = standingTiles.map { it.toDomain(registry) },
    winningTile = winningTile?.toDomain(registry),
    melds = melds.map { meld -> StatisticsWonMeld(tiles = meld.tiles.map { it.toDomain(registry) }, faceDownIndexes = meld.faceDownIndexes.toSet()) },
    detailFields = detailFields.map { WinSettlementDetailField(it.id, it.value.toDomain(registry)) },
)
