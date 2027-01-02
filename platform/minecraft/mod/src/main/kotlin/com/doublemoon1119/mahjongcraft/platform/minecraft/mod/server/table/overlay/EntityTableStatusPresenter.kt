package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toBlockPos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.worldOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid

/**
 * 使用 Minecraft entity 呈現桌面局況面板。找到這一場既有的就更新，找不到才生成。
 *
 * @property server 這個世界的伺服器，以它解析桌子所在的世界。
 * @property spawnGateway 透過平台入口生成面板 entity。
 */
class EntityTableStatusPresenter(
    private val server: MinecraftServer,
    private val spawnGateway: EntitySpawnGateway,
) : TableStatusPresenter,
    TableWorldEntityClearer {
    override fun present(presentation: TableStatusPresentation): Boolean {
        val world = server.worldOf(presentation.tableLocation) ?: return false
        val controllerPos = presentation.tableLocation.toBlockPos()
        val table = MahjongTableLookup.find(world, controllerPos, presentation.tableId)
            ?: return false
        if (table.facing != presentation.tableFacing) {
            return false
        }

        val placement = MahjongTileTableLayout.tableStatusPlacement(controllerPos.x, controllerPos.y, controllerPos.z)

        val displays = findManagedDisplays(world, presentation.tableId, presentation.matchId, controllerPos)
        displays.drop(1).forEach(MahjongTableStatusEntity::discard)
        val existing = displays.firstOrNull()
        if (existing != null) {
            existing.show(presentation.content, presentation.tableFacing)
            existing.placeAt(placement.x, placement.y, placement.z, placement.yaw, 0.0f)
        } else {
            val display = MahjongTableStatusEntity(type = ModEntities.mahjongTableStatus, world = world).apply {
                show(presentation.content, presentation.tableFacing)
                placeAt(placement.x, placement.y, placement.z, placement.yaw, 0.0f)
                assignToTable(presentation.tableId, presentation.matchId)
            }
            if (!spawnGateway.spawn(world, display, "table-status", presentation.tableId)) {
                return false
            }
        }
        table.blockEntity.setChanged()
        return true
    }

    override fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int = server.worldOf(tableLocation)?.let { world ->
        findManagedDisplays(world, tableId, matchId, tableLocation.toBlockPos()).onEach(MahjongTableStatusEntity::discard).size
    } ?: 0

    /** 見 [TableWorldEntityClearer.findIn]。 */
    override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = TableOverlayEntitySearch.find(MahjongTableStatusEntity::class.java, world, tableId, controllerPos)

    /**
     * 找出這張桌子這一場的面板，見 [TableOverlayEntitySearch.findOfMatch]。
     *
     * @param world 要搜尋的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param matchId 場次。
     * @param controllerPos 桌子控制方塊位置。
     * @return 屬於這一場的面板。
     */
    private fun findManagedDisplays(world: ServerLevel, tableId: Uuid, matchId: Uuid, controllerPos: BlockPos): List<MahjongTableStatusEntity> = TableOverlayEntitySearch.findOfMatch(MahjongTableStatusEntity::class.java, world, tableId, matchId, controllerPos, MahjongTableStatusEntity::managedMatchId)
}
