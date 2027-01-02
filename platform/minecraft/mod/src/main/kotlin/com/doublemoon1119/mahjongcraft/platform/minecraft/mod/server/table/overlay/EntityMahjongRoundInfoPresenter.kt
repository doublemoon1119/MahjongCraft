package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toBlockPos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.EntityMahjongTileWallPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.worldOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongRoundInfoPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongRoundInfoPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.MahjongRoundInfoPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid

/**
 * 使用 Minecraft entity 呈現桌面中央局況顯示——比照
 * [EntityMahjongTileWallPresenter] 的
 * 「找到既有的就更新，找不到才生成」模式，不是每次都整批換新（見 [MahjongRoundInfoPresenter] KDoc）。
 *
 * @property server 這個世界的伺服器，以它解析桌子所在的世界。
 * @property spawnGateway 透過平台入口生成局況顯示 entity。
 */
class EntityMahjongRoundInfoPresenter(
    private val server: MinecraftServer,
    private val spawnGateway: EntitySpawnGateway,
) : MahjongRoundInfoPresenter,
    TableWorldEntityClearer {
    override fun present(presentation: MahjongRoundInfoPresentation): MahjongRoundInfoPresentationResult {
        val world = server.worldOf(presentation.tableLocation) ?: return MahjongRoundInfoPresentationResult.TABLE_NOT_FOUND
        val controllerPos = presentation.tableLocation.toBlockPos()
        val table = MahjongTableLookup.find(world, controllerPos, presentation.tableId)
            ?: return MahjongRoundInfoPresentationResult.TABLE_NOT_FOUND
        if (table.facing != presentation.tableFacing) {
            return MahjongRoundInfoPresentationResult.TABLE_NOT_FOUND
        }

        val placement = MahjongTileTableLayout.roundInfoDisplayPlacement(controllerPos.x, controllerPos.y, controllerPos.z)

        val existing = findManagedDisplays(world, presentation.tableId, presentation.matchId, controllerPos).firstOrNull()
        if (existing != null) {
            existing.applyPresentation(presentation)
            existing.placeAt(placement.x, placement.y, placement.z, placement.yaw, 0.0f)
        } else {
            val display = MahjongRoundInfoEntity(type = ModEntities.mahjongRoundInfo, world = world).apply {
                applyPresentation(presentation)
                placeAt(placement.x, placement.y, placement.z, placement.yaw, 0.0f)
                assignToTable(presentation.tableId, presentation.matchId)
            }
            if (!spawnGateway.spawn(world, display, "round-info", presentation.tableId)) {
                return MahjongRoundInfoPresentationResult.SPAWN_FAILED
            }
        }
        table.blockEntity.setChanged()
        return MahjongRoundInfoPresentationResult.PRESENTED
    }

    override fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int = server.worldOf(tableLocation)?.let { world ->
        findManagedDisplays(world, tableId, matchId, tableLocation.toBlockPos()).onEach(MahjongRoundInfoEntity::discard).size
    } ?: 0

    override fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int = server.worldOf(tableLocation)?.let { clearIn(it, tableId, tableLocation.toBlockPos()) } ?: 0

    /** 見 [TableWorldEntityClearer.findIn]。 */
    override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = TableOverlayEntitySearch.find(MahjongRoundInfoEntity::class.java, world, tableId, controllerPos)

    /**
     * 把呈現資料的原始數值套到 entity 上——不在這裡格式化成文字，翻譯要交給 client 端 renderer 依各自
     * 語系解析，見 [MahjongRoundInfoEntity] KDoc。
     *
     * @param presentation 局況顯示的原始呈現資料。
     */
    private fun MahjongRoundInfoEntity.applyPresentation(presentation: MahjongRoundInfoPresentation) {
        lines = presentation.lines
        maximumFaceUpWallTiles = presentation.maximumFaceUpWallTiles
    }

    /**
     * 找出這張桌子這一場的面板，見 [TableOverlayEntitySearch.findOfMatch]。
     *
     * @param world 要搜尋的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param matchId 場次。
     * @param controllerPos 桌子控制方塊位置。
     * @return 屬於這一場的面板。
     */
    private fun findManagedDisplays(world: ServerLevel, tableId: Uuid, matchId: Uuid, controllerPos: BlockPos): List<MahjongRoundInfoEntity> = TableOverlayEntitySearch.findOfMatch(MahjongRoundInfoEntity::class.java, world, tableId, matchId, controllerPos, MahjongRoundInfoEntity::managedMatchId)
}
