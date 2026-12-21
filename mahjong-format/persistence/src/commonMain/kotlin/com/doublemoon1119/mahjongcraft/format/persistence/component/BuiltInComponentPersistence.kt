package com.doublemoon1119.mahjongcraft.format.persistence.component

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.ComponentPersistenceDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.ComponentPersistenceRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.component.internal.ComponentStringPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.component.internal.TileFaceAccessPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.component.internal.WinnerHandPersistenceDto
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHand
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandAudience
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import com.doublemoon1119.mahjongcraft.logic.tile.component.BuiltInTileComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileFaceAccess
import kotlin.uuid.Uuid
/**
 * 透過與第三方相同的入口登記規則中立的標準組件保存轉換。
 *
 * @param registry 要登記的保存 registry。
 */
@MahjongCraftPlatformApi
fun registerBuiltInComponentPersistence(registry: ComponentPersistenceRegistrar) {
    registry.register(
        definition = ComponentPersistenceDefinition(
            component = BuiltInTileComponents.FACE_ACCESS,
            serializer = TileFaceAccessPersistenceDto.serializer(),
            toDto = { access ->
                when (access) {
                    TileFaceAccess.None -> TileFaceAccessPersistenceDto("NONE", emptySet())
                    TileFaceAccess.Public -> TileFaceAccessPersistenceDto("PUBLIC", emptySet())
                    is TileFaceAccess.Players -> TileFaceAccessPersistenceDto("PLAYERS", access.playerIds.map(Uuid::toString).toSet())
                }
            },
            toDomain = { dto ->
                when (dto.kind) {
                    "NONE" -> {
                        require(dto.playerIds.isEmpty())
                        TileFaceAccess.None
                    }
                    "PUBLIC" -> {
                        require(dto.playerIds.isEmpty())
                        TileFaceAccess.Public
                    }
                    "PLAYERS" -> TileFaceAccess.Players(dto.playerIds.map(::parseCanonicalUuid).toSet())
                    else -> error("Unknown saved tile access kind: ${dto.kind}")
                }
            },
        ),
    )
    registry.register(
        definition = ComponentPersistenceDefinition(
            component = BuiltInTileComponents.POSE,
            serializer = ComponentStringPersistenceDto.serializer(),
            toDto = { ComponentStringPersistenceDto(it.name) },
            toDomain = { TilePose.valueOf(it.value) },
        ),
    )
    registry.register(
        definition = ComponentPersistenceDefinition(
            component = BuiltInTileComponents.APPEARANCE,
            serializer = ComponentStringPersistenceDto.serializer(),
            toDto = ::ComponentStringPersistenceDto,
            toDomain = { it.value },
        ),
    )
    registry.register(
        definition = ComponentPersistenceDefinition(
            component = BuiltInPlayerComponents.WINNER_HAND,
            serializer = WinnerHandPersistenceDto.serializer(),
            toDto = { WinnerHandPersistenceDto(it.pose.name, it.audience.name) },
            toDomain = { WinnerHand(WinnerHandPose.valueOf(it.pose), WinnerHandAudience.valueOf(it.audience)) },
        ),
    )
    registry.register(
        definition = ComponentPersistenceDefinition(
            component = BuiltInTileComponents.TRANSPARENT,
            serializer = ComponentUnitPersistenceDto.serializer(),
            toDto = { ComponentUnitPersistenceDto },
            toDomain = {},
        ),
    )
}
