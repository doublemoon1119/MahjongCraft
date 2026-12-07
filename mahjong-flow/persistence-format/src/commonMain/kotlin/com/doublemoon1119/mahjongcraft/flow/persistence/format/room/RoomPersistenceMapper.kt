package com.doublemoon1119.mahjongcraft.flow.persistence.format.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.persistence.format.config.toDomain
import com.doublemoon1119.mahjongcraft.flow.persistence.format.config.toPersistenceDto
import com.doublemoon1119.mahjongcraft.flow.persistence.format.core.PersistenceDtoRegistry
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import kotlin.uuid.Uuid

/**
 * 將 Room 權威領域狀態轉換成完整 persistence DTO。
 *
 * @param ruleConfigRegistry 規則設定的持久化轉換註冊表。
 * @return 包含原模型資料的持久化 DTO。
 */
fun Room.toPersistenceDto(
    ruleConfigRegistry: PersistenceDtoRegistry<MahjongRuleConfig>,
): RoomPersistenceDto = RoomPersistenceDto(
    id = id.toString(),
    hostId = hostId.toString(),
    config = ruleConfigRegistry.encode(gameConfig.ruleConfig),
    flowConfig = gameConfig.flowConfig.toPersistenceDto(),
    playerIds = playerIds.map(Uuid::toString),
    readyPlayerIds = readyPlayerIds.map(Uuid::toString),
    aiPlayerStrategyKeys = aiPlayerStrategyKeys.mapKeys { it.key.toString() },
    admission = admission.toPersistenceDto(),
    lastMatchId = lastMatchId?.toString(),
)

/**
 * 將 Room persistence DTO 驗證並還原成權威領域狀態。
 *
 * @param ruleConfigRegistry 規則設定的持久化轉換註冊表。
 * @return 還原的領域模型。
 */
fun RoomPersistenceDto.toDomain(
    ruleConfigRegistry: PersistenceDtoRegistry<MahjongRuleConfig>,
): Room = Room(
    id = parseCanonicalUuid(id),
    hostId = parseCanonicalUuid(hostId),
    gameConfig = GameConfig(
        ruleConfig = ruleConfigRegistry.decode(config),
        flowConfig = flowConfig.toDomain(),
    ),
    playerIds = playerIds.map(::parseCanonicalUuid),
    readyPlayerIds = readyPlayerIds.map(::parseCanonicalUuid),
    aiPlayerStrategyKeys = aiPlayerStrategyKeys.mapKeys { parseCanonicalUuid(it.key) },
    admission = admission.toDomain(),
    lastMatchId = lastMatchId?.let(::parseCanonicalUuid),
)
