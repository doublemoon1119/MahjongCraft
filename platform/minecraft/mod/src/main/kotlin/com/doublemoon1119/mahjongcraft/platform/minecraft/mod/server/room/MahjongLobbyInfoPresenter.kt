package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongLobbyInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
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
 * 建立、更新及清除一桌唯一的等待中遊戲提示。
 *
 * @property server 這個世界的伺服器，以它解析桌子所在的世界。
 * @property locations 查詢麻將桌位置索引。
 * @property spawnGateway 透過平台入口生成提示實體。
 * @property moduleRegistry 解析遊戲規則所屬模組。
 */
class MahjongLobbyInfoPresenter(
    private val server: MinecraftServer,
    private val locations: TableLocationRegistry,
    private val spawnGateway: EntitySpawnGateway,
    private val moduleRegistry: MahjongModuleRegistry,
) : TableWorldEntityClearer {
    /**
     * 建立或更新指定桌子的提示實體，並清除該桌多餘的重複實體。
     *
     * @param tableId 桌子 UUID。
     * @param config 該等待室目前的遊戲設定，用於解析規則模組。
     * @param playerCount 目前等待室人數。
     * @return 桌子位置、世界、方塊或實體生成條件皆符合並完成呈現時為 true。
     */
    fun present(tableId: Uuid, config: GameConfig, playerCount: Int): Boolean {
        val location = locations.get(tableId)?.location ?: return false
        val world = resolveWorld(location) ?: return false
        val controllerPos = BlockPos(location.x, location.y, location.z)
        MahjongTableLookup.find(world, controllerPos, tableId) ?: return false
        val placement = MahjongTileTableLayout.roundInfoDisplayPlacement(controllerPos.x, controllerPos.y, controllerPos.z)
        val existingEntities = findAll(world, tableId, controllerPos)
        val entity = existingEntities.firstOrNull() ?: MahjongLobbyInfoEntity(type = ModEntities.mahjongLobbyInfo, world = world).also {
            it.assignToTable(tableId, controllerPos)
            if (!spawnGateway.spawn(world, it, "lobby-info", tableId)) return false
        }
        existingEntities.drop(1).forEach(MahjongLobbyInfoEntity::discard)
        entity.ruleModuleId = moduleRegistry.getModule(config.ruleConfig).id
        entity.playerCount = playerCount
        entity.maximumPlayerCount = config.ruleConfig.maxPlayers
        entity.moveTo(placement.x, placement.y, placement.z, placement.yaw, 0f)
        return true
    }

    /**
     * 移除指定桌子附近所有由此 presenter 管理的提示實體。
     *
     * @param tableId 桌子 UUID。
     * @return 實際移除的提示實體數量。位置或世界無法解析時為 0。
     */
    fun clear(tableId: Uuid): Int {
        val location = locations.get(tableId)?.location ?: return 0
        val world = resolveWorld(location) ?: return 0
        return clearIn(world, tableId, BlockPos(location.x, location.y, location.z))
    }

    /** 見 [TableWorldEntityClearer.findIn]。 */
    override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = findAll(world, tableId, controllerPos)

    /**
     * 以明確的世界與桌位移除這張桌子的提示實體，不經位置索引。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 移除的提示實體數量。
     */
    override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int = findAll(world, tableId, controllerPos).onEach(MahjongLobbyInfoEntity::discard).size

    /**
     * 找出控制方塊附近且登記為指定桌子的提示實體。
     *
     * @param world 要搜尋的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊座標。
     * @return 搜尋範圍內所有符合桌子 UUID 的提示實體。
     */
    private fun findAll(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<MahjongLobbyInfoEntity> = world.getEntitiesOfClass(MahjongLobbyInfoEntity::class.java, AABB(controllerPos).inflate(4.0)) {
        it.managedTableId == tableId
    }

    /**
     * 依位置中的維度 ID 解析這個世界的伺服器上的世界。
     *
     * @param location 桌子所在位置。
     * @return 對應的伺服器世界。維度 ID 無效或世界未載入時為 null。
     */
    private fun resolveWorld(location: TableLocation): ServerLevel? {
        val identifier = ResourceLocation.tryParse(location.dimensionId) ?: return null
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, identifier))
    }
}
