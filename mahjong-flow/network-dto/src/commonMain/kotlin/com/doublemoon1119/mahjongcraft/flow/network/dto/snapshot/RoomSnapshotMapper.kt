package com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.room.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.network.dto.api.extension.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.flow.network.dto.config.toDomain
import com.doublemoon1119.mahjongcraft.flow.network.dto.config.toDto
import kotlin.uuid.Uuid

/**
 * 將領域資料轉換為網路 DTO。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun RoomSnapshot.toDto(registries: NetworkDtoConverter): RoomSnapshotDto = RoomSnapshotDto(
    id = id.toString(),
    hostId = hostId.toString(),
    gameConfig = gameConfig.toDto(registries),
    playerIds = playerIds.map { it.toString() },
    readyPlayerIds = readyPlayerIds.map { it.toString() },
    aiPlayerIds = aiPlayerIds.map { it.toString() },
    aiPlayerStrategyKeys = aiPlayerStrategyKeys.mapKeys { it.key.toString() },
    canStart = canStart,
    isHost = isHost,
    isInRoom = isInRoom,
    excludedPlayerIds = excludedPlayerIds.map(Uuid::toString),
    excludedAiPlayerIds = excludedAiPlayerIds.map(Uuid::toString),
    excludedParticipantIdentities = excludedParticipantIdentities.entries.associate { (member, identity) ->
        member.toString() to RoomParticipantIdentityDto(identity.sourceId, identity.subjectId.toString())
    },
)

/**
 * 將網路 DTO 還原為領域資料。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun RoomSnapshotDto.toDomain(registries: NetworkDtoConverter): RoomSnapshot = RoomSnapshot(
    id = parseCanonicalUuid(id),
    hostId = parseCanonicalUuid(hostId),
    gameConfig = gameConfig.toDomain(registries),
    playerIds = playerIds.map { parseCanonicalUuid(it) },
    readyPlayerIds = readyPlayerIds.map { parseCanonicalUuid(it) },
    aiPlayerIds = aiPlayerIds.map { parseCanonicalUuid(it) },
    aiPlayerStrategyKeys = aiPlayerStrategyKeys.mapKeys { parseCanonicalUuid(it.key) },
    canStart = canStart,
    isHost = isHost,
    isInRoom = isInRoom,
    excludedPlayerIds = excludedPlayerIds.map(::parseCanonicalUuid),
    excludedAiPlayerIds = excludedAiPlayerIds.map(::parseCanonicalUuid),
    excludedParticipantIdentities = excludedParticipantIdentities.entries.associate { (member, identity) ->
        parseCanonicalUuid(member) to RoomParticipantIdentity(identity.sourceId, parseCanonicalUuid(identity.subjectId))
    },
)
