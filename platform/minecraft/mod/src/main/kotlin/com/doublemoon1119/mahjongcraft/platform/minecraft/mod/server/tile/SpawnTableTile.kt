package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 建立首次離開牌池的桌面牌，等到落下動畫開始才顯示。
 *
 * 同一個 UUID 仍被擁有者已不是場地目前場次的受管理舊牌佔用時，先同步移除舊牌再生成，見 [isStaleOccupant]。
 * 牌以 [tileScale] 的大小生成，這是所屬牌桌規則的牌縮放倍率。
 */
internal fun spawnTableTile(
    gateway: EntitySpawnGateway,
    world: ServerLevel,
    tableId: Uuid,
    matchId: Uuid,
    tileId: Uuid,
    placement: MahjongTileWallPlacement,
    tileScale: Double,
): MahjongTileEntity? {
    (world.getEntity(ManagedTileEntityIds.entityId(matchId, tileId).toJavaUuid()) as? MahjongTileEntity)
        ?.takeIf { occupant ->
            isStaleOccupant(occupant.managedByGame) { ManagedEntityOwnership.ofMatch(world, occupant.managedTableId, occupant.managedMatchId) }
        }
        ?.discard()
    val tile = ManagedTileEntityIds.create(ModEntities.mahjongTile, world, tableId, matchId, tileId, tileScale).apply {
        placeAt(placement.x, placement.y, placement.z, placement.yaw, 0.0f)
        isInvisible = true
    }
    return tile.takeIf { gateway.spawn(world, it, "table-tile", tableId) }
}

/**
 * 佔用同一個 UUID 的牌是否可以為新的牌讓位。
 *
 * 只有受管理、擁有者已不是場地目前場次的牌讓位；自由放置的牌、目前場次的牌與擁有者無法判斷的牌都保留，新的牌生成失敗。
 *
 * @param managedByGame 佔用的牌是否由牌局管理。
 * @param ownership 判斷佔用的牌的擁有者；只在受管理時判斷。
 * @return 可以移除佔用的牌時為 true。
 */
internal fun isStaleOccupant(managedByGame: Boolean, ownership: () -> ManagedOwnership): Boolean = managedByGame && ownership() == ManagedOwnership.GONE
