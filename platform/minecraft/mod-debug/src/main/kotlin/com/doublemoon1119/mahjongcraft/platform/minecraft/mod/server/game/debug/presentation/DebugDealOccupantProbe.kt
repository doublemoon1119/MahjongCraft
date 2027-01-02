package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.InitialDealProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 讓自動測試在沒有實體牌牆的發牌生成一張牌之前，先在那張牌的 UUID 上放一張屬於舊場的牌。
 *
 * - 一次只準備一張桌子的一場；第一次通知時放置並取消準備。
 * - 全部在伺服器執行緒使用。
 */
internal class DebugDealOccupantProbe : InitialDealProbe {
    /**
     * 準備好的放置。
     *
     * @property tableId 牌桌。
     * @property matchId 發牌所屬的場次。
     * @property occupantMatchId 放置的牌所屬的舊場次。
     */
    private data class Armed(val tableId: Uuid, val matchId: Uuid, val occupantMatchId: Uuid)

    /**
     * 放置的結果。
     *
     * @property tileId 被佔用 UUID 的牌。
     * @property occupant 放置的牌。
     * @property inWorld 放置之後這個實例是否就是世界中那個 UUID 的實體。
     */
    data class Placed(val tileId: Uuid, val occupant: MahjongTileEntity, val inWorld: Boolean)

    /** 準備好的放置；沒有準備時為 null。 */
    @Volatile private var armed: Armed? = null

    /** 最近一次放置的結果。 */
    @Volatile var placed: Placed? = null
        private set

    /**
     * 準備在下一張生成的牌之前放置佔用的牌，並清除上一次的結果。
     *
     * @param tableId 牌桌。
     * @param matchId 發牌所屬的場次。
     * @param occupantMatchId 放置的牌所屬的舊場次。
     */
    fun arm(tableId: Uuid, matchId: Uuid, occupantMatchId: Uuid) {
        placed = null
        armed = Armed(tableId, matchId, occupantMatchId)
    }

    /** 取消準備、移除還在世界中的佔用牌（只移除這個實例，同 UUID 的新牌不受影響），並清除結果。 */
    fun disarm() {
        armed = null
        placed?.occupant?.takeUnless { it.isRemoved }?.discard()
        placed = null
    }

    override fun beforeTileSpawn(world: ServerLevel, tableId: Uuid, matchId: Uuid, tileId: Uuid, placement: MahjongTileWallPlacement) {
        val current = armed?.takeIf { it.tableId == tableId && it.matchId == matchId } ?: return
        armed = null
        val uuid = ManagedTileEntityIds.entityId(matchId, tileId).toJavaUuid()
        val occupant = ManagedTileEntityIds.create(ModEntities.mahjongTile, world, tableId, current.occupantMatchId, tileId, TableTileLayoutProfile.STANDARD.tileScale).apply {
            setUUID(uuid)
            placeAt(placement.x, placement.y, placement.z, placement.yaw, 0.0f)
        }
        world.addFreshEntity(occupant)
        placed = Placed(tileId = tileId, occupant = occupant, inWorld = world.getEntity(uuid) === occupant && !occupant.isRemoved)
    }
}
