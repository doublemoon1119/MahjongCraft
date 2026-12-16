package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongPlayerScoreChange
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
 * Minecraft 的一桌一 entity 玩家公開資訊 presenter。
 *
 * @property server 這個世界的伺服器，以它解析桌子所在的世界。
 * @property spawnGateway 透過平台入口生成玩家資訊 entity。
 */
class EntityMahjongPlayerInfoPresenter(private val server: MinecraftServer, private val spawnGateway: EntitySpawnGateway) :
    MahjongPlayerInfoPresenter,
    TableWorldEntityClearer {
    override fun present(
        presentation: MahjongPlayerInfoPresentation,
        tableLocation: TableLocation,
        tableFacing: MahjongTableFacing,
    ): MahjongPlayerInfoPresentationResult {
        val world = resolveWorld(tableLocation) ?: return MahjongPlayerInfoPresentationResult.TABLE_NOT_FOUND
        val controllerPos = tableLocation.toBlockPos()
        val table = MahjongTableLookup.find(world, controllerPos, presentation.tableId)
            ?.takeIf { it.facing == tableFacing }
            ?: return MahjongPlayerInfoPresentationResult.TABLE_NOT_FOUND

        val entity = find(world, presentation.tableId, presentation.matchId, controllerPos) ?: MahjongPlayerInfoEntity(type = ModEntities.mahjongPlayerInfo, world = world).apply {
            moveTo(controllerPos.x + 0.5, controllerPos.y.toDouble(), controllerPos.z + 0.5, 0f, 0f)
            assignToTable(presentation.tableId, presentation.matchId, controllerPos)
            if (!spawnGateway.spawn(world, this, "player-info", presentation.tableId)) return MahjongPlayerInfoPresentationResult.SPAWN_FAILED
        }
        entity.players = presentation.players
        entity.dealerPlayerId = presentation.dealerPlayerId
        entity.tableFacing = tableFacing
        table.blockEntity.setChanged()
        return MahjongPlayerInfoPresentationResult.PRESENTED
    }

    override fun hideUntil(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation, gameTime: Long) {
        val world = resolveWorld(tableLocation) ?: return
        find(world, tableId, matchId, tableLocation.toBlockPos())?.hideUntil(gameTime)
    }

    override fun showScoreChanges(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation, changes: List<MahjongPlayerScoreChange>) {
        if (changes.isEmpty()) return
        val world = resolveWorld(tableLocation) ?: return
        val entity = find(world, tableId, matchId, tableLocation.toBlockPos()) ?: return
        entity.scoreChanges = entity.scoreChanges.filter { it.endGameTime > world.gameTime } + changes
    }

    override fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int = resolveWorld(tableLocation)?.let { world ->
        findAll(world, tableId, matchId, tableLocation.toBlockPos()).onEach(MahjongPlayerInfoEntity::discard).size
    } ?: 0

    override fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int = resolveWorld(tableLocation)?.let { clearIn(it, tableId, tableLocation.toBlockPos()) } ?: 0

    /** 見 [TableWorldEntityClearer.findIn]。 */
    override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = findAll(world, tableId, matchId = null, pos = controllerPos)

    /**
     * 以明確的世界與桌位清除這張桌子由這個 presenter 管理的實體。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 移除的實體數量。
     */
    override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        val displays = findAll(world, tableId, matchId = null, pos = controllerPos)
        displays.forEach(MahjongPlayerInfoEntity::discard)
        return displays.size
    }

    /**
     * 依桌子位置的維度 ID 找出已載入的伺服器世界。
     *
     * @param location 桌子位置。
     * @return 對應世界。無法解析或尚未載入時為 null。
     */
    private fun resolveWorld(location: TableLocation): ServerLevel? {
        val identifier = ResourceLocation.tryParse(location.dimensionId) ?: return null
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, identifier))
    }

    /**
     * 找出桌子附近第一個由該桌這一場管理的玩家資訊 entity。
     *
     * @param world 要搜尋的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param matchId 場次。
     * @param pos 桌子 controller 方塊位置。
     * @return 找到的 entity。不存在時為 null。
     */
    private fun find(world: ServerLevel, tableId: Uuid, matchId: Uuid, pos: BlockPos): MahjongPlayerInfoEntity? = findAll(world, tableId, matchId, pos).firstOrNull()

    /**
     * 搜尋桌子 controller 附近且 table UUID（與場次）相符的玩家資訊 entity。
     *
     * @param world 要搜尋的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param matchId 場次。null 表示不分場次（只用在整張桌子的清除）。
     * @param pos 桌子 controller 方塊位置。
     * @return 符合的 entity 清單。
     */
    private fun findAll(world: ServerLevel, tableId: Uuid, matchId: Uuid?, pos: BlockPos): List<MahjongPlayerInfoEntity> = world.getEntitiesOfClass(
        MahjongPlayerInfoEntity::class.java,
        AABB(pos).inflate(TableOverlayEntitySearch.HORIZONTAL_RADIUS, TableOverlayEntitySearch.VERTICAL_RADIUS, TableOverlayEntitySearch.HORIZONTAL_RADIUS),
    ) { it.managedTableId == tableId }
        .let { displays -> ManagedEntityOwnership.scopeToMatch(world, displays, tableId, matchId, MahjongPlayerInfoEntity::managedMatchId) }

    /**
     * 將版本無關桌子位置轉為 Minecraft 方塊位置。
     *
     * @return 對應的 Minecraft 方塊座標。
     */
    private fun TableLocation.toBlockPos() = BlockPos(x, y, z)
}
