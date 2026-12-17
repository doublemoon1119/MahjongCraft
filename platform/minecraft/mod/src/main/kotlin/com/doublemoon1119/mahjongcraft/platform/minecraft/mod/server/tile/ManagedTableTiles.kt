package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid

/**
 * 一張桌子在世界中的正式管理中麻將牌：解析桌子所在的世界，並在控制方塊附近依桌子與場次找出或清除牌。
 *
 * 牌牆與玩家區域的 presenter 移動的是同一批牌（手牌從牌牆領走，不重新生成），所以兩者用同一個搜尋範圍與比對規則，不分牌的角色。
 *
 * @property server 這個世界的伺服器，以它解析桌子所在的世界。
 */
internal class ManagedTableTiles(private val server: MinecraftServer) : TableWorldEntityClearer {
    /**
     * 由版本無關 dimension ID 取得這個世界的伺服器上的世界。
     *
     * @param location 桌子位置。
     * @return 對應的已載入伺服器世界。ID 無效或未載入時為 null。
     */
    fun world(location: TableLocation): ServerLevel? {
        val identifier = ResourceLocation.tryParse(location.dimensionId) ?: return null
        val worldKey = ResourceKey.create(Registries.DIMENSION, identifier)
        return server.getLevel(worldKey)
    }

    /**
     * 只查詢桌子結構附近並以同步 UUID 精確篩選，避免掃描整個 dimension。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param matchId 場次。null 表示不分場次（只用在整張桌子的清除）。
     * @param controllerPos 桌子控制方塊位置。
     * @return 搜尋範圍內由該桌（與該場次）管理的牌 entity。
     */
    fun find(
        world: ServerLevel,
        tableId: Uuid,
        matchId: Uuid?,
        controllerPos: BlockPos,
    ): List<MahjongTileEntity> = world.getEntitiesOfClass(
        MahjongTileEntity::class.java,
        AABB(controllerPos).inflate(TILE_SEARCH_HORIZONTAL, TILE_SEARCH_VERTICAL, TILE_SEARCH_HORIZONTAL),
    ) { tile -> tile.managedTableId == tableId }
        .let { tiles -> ManagedEntityOwnership.scopeToMatch(world, tiles, tableId, matchId, MahjongTileEntity::managedMatchId) }

    /**
     * 清除桌子控制方塊周圍、屬於 [matchId] 這一場的所有正式管理中麻將牌。
     *
     * @param tableId 桌子 UUID。
     * @param matchId 要清除的場次。
     * @param tableLocation 桌子位置。
     * @return 移除的牌 entity 數量。世界未載入時為 0。
     */
    fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int = world(tableLocation)?.let { world ->
        find(world, tableId, matchId, tableLocation.toBlockPos()).onEach(MahjongTileEntity::discard).size
    } ?: 0

    /**
     * 清除桌子控制方塊周圍且 table UUID 相符的所有正式管理中麻將牌，不分場次。
     *
     * @param tableId 桌子 UUID。
     * @param tableLocation 桌子位置。
     * @return 移除的牌 entity 數量。世界未載入時為 0。
     */
    fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int = world(tableLocation)?.let { clearIn(it, tableId, tableLocation.toBlockPos()) } ?: 0

    /** 見 [TableWorldEntityClearer.findIn]。 */
    override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = find(world, tableId, matchId = null, controllerPos = controllerPos)

    /** 見 [TableWorldEntityClearer.clearIn]。 */
    override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        val tiles = find(world, tableId, matchId = null, controllerPos = controllerPos)
        tiles.forEach(MahjongTileEntity::discard)
        return tiles.size
    }

    /** 查詢範圍。 */
    private companion object {
        /** 控制方塊周圍查詢正式管理中麻將牌的水平半徑。 */
        const val TILE_SEARCH_HORIZONTAL: Double = 2.0

        /** 控制方塊周圍查詢正式管理中麻將牌的垂直半徑。 */
        const val TILE_SEARCH_VERTICAL: Double = 2.0
    }
}

/**
 * 將版本無關 table location 轉回 Minecraft 方塊座標。
 *
 * @return 對應的 Minecraft 方塊座標。
 */
internal fun TableLocation.toBlockPos(): BlockPos = BlockPos(x, y, z)
