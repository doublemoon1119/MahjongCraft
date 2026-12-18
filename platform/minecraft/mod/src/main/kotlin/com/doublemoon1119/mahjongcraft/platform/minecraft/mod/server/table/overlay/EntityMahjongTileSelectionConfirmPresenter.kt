package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ManagedEntityOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileSelectionConfirmEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongTileSelectionConfirmPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongTileSelectionConfirmPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.MahjongTileSelectionConfirmPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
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
 * 使用 Minecraft entity 呈現多選選牌確認面板。
 *
 * - 一組面板由 [MahjongTileTableLayout.TILE_SELECTION_CONFIRM_SEGMENT_COUNT] 個 entity 拼成，見
 *   `MahjongTileSelectionConfirmEntity` 的 KDoc。
 * - 與 [EntityMahjongRoundInfoPresenter] 不同，[present] 不更新既有的面板：這位玩家已有同一決策的完整一組時不動，
 *   否則先清掉既有的整組，再生成一組全新的。
 * - 這個呈現只在多選選牌開始時觸發一次，不會頻繁呼叫，重新生成的成本可以忽略。
 *
 * @property server 這個世界的伺服器，以它解析桌子所在的世界。
 * @property spawnGateway 透過平台入口生成面板 entity。
 */
class EntityMahjongTileSelectionConfirmPresenter(
    private val server: MinecraftServer,
    private val spawnGateway: EntitySpawnGateway,
) : MahjongTileSelectionConfirmPresenter,
    TableWorldEntityClearer {
    override fun present(presentation: MahjongTileSelectionConfirmPresentation): MahjongTileSelectionConfirmPresentationResult {
        val world = resolveWorld(presentation.tableLocation) ?: return MahjongTileSelectionConfirmPresentationResult.TABLE_NOT_FOUND
        val controllerPos = presentation.tableLocation.toBlockPos()
        val table = MahjongTableLookup.find(world, controllerPos, presentation.tableId)
            ?: return MahjongTileSelectionConfirmPresentationResult.TABLE_NOT_FOUND
        if (table.facing != presentation.tableFacing) {
            return MahjongTileSelectionConfirmPresentationResult.TABLE_NOT_FOUND
        }

        val existing = findManagedPanelsForHolder(world, presentation.tableId, presentation.matchId, controllerPos, presentation.holderId)
        // 同一決策重複送達的開始：完整的一組已在，不重裝。上次生成失敗時面板已全部移除，這裡會重新生成。
        val complete = existing.size == MahjongTileTableLayout.TILE_SELECTION_CONFIRM_SEGMENT_COUNT && existing.all { it.decisionKey == presentation.decisionKey }
        if (complete) return MahjongTileSelectionConfirmPresentationResult.PRESENTED
        existing.forEach { it.discard() }

        val primarySegmentIndex = (MahjongTileTableLayout.TILE_SELECTION_CONFIRM_SEGMENT_COUNT - 1) / 2
        val spawned = mutableListOf<MahjongTileSelectionConfirmEntity>()
        repeat(MahjongTileTableLayout.TILE_SELECTION_CONFIRM_SEGMENT_COUNT) { segmentIndex ->
            val placement = MahjongTileTableLayout.tileSelectionConfirmPlacement(
                controllerX = controllerPos.x,
                controllerY = controllerPos.y,
                controllerZ = controllerPos.z,
                tableFacing = presentation.tableFacing,
                seatLayout = presentation.seatLayout,
                tileLayout = presentation.tileLayout,
                seatIndex = presentation.seatIndex,
                segmentIndex = segmentIndex,
            )
            val panel = MahjongTileSelectionConfirmEntity(type = ModEntities.mahjongTileSelectionConfirm, world = world).apply {
                assignToHolder(
                    tableId = presentation.tableId,
                    matchId = presentation.matchId,
                    playerId = presentation.holderId,
                    decisionKey = presentation.decisionKey,
                    decision = presentation.decision,
                    segmentIndex = segmentIndex,
                    isPrimary = segmentIndex == primarySegmentIndex,
                )
                moveTo(placement.x, placement.y, placement.z, placement.yaw, 0.0f)
            }
            if (!spawnGateway.spawn(world, panel, "tile-selection-confirm", presentation.tableId)) {
                spawned.forEach { it.discard() }
                return MahjongTileSelectionConfirmPresentationResult.SPAWN_FAILED
            }
            spawned += panel
        }
        return MahjongTileSelectionConfirmPresentationResult.PRESENTED
    }

    override fun clearForPlayer(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation, holderId: Uuid, decisionKey: String): Int {
        val world = resolveWorld(tableLocation) ?: return 0
        val controllerPos = tableLocation.toBlockPos()
        val panels = findManagedPanelsForHolder(world, tableId, matchId, controllerPos, holderId).filter { it.decisionKey == decisionKey }
        panels.forEach { it.discard() }
        return panels.size
    }

    override fun clear(tableId: Uuid, matchId: Uuid, tableLocation: TableLocation): Int = resolveWorld(tableLocation)?.let { world ->
        findManagedPanels(world, tableId, matchId, tableLocation.toBlockPos()).onEach { it.discard() }.size
    } ?: 0

    override fun clearTable(tableId: Uuid, tableLocation: TableLocation): Int = resolveWorld(tableLocation)?.let { clearIn(it, tableId, tableLocation.toBlockPos()) } ?: 0

    /** 見 [TableWorldEntityClearer.findIn]。 */
    override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = findManagedPanels(world, tableId, matchId = null, controllerPos = controllerPos)

    /**
     * 以明確的世界與桌位清除這張桌子由這個 presenter 管理的實體。
     *
     * @param world 桌子所在的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param controllerPos 桌子控制方塊位置。
     * @return 移除的實體數量。
     */
    override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int {
        val panels = findManagedPanels(world, tableId, matchId = null, controllerPos = controllerPos)
        panels.forEach { it.discard() }
        return panels.size
    }

    /**
     * 由版本無關 dimension ID 取得這個世界的伺服器上的世界。
     *
     * @param location 桌子位置。
     * @return 對應的已載入伺服器世界。無法解析時為 null。
     */
    private fun resolveWorld(location: TableLocation): ServerLevel? {
        val identifier = ResourceLocation.tryParse(location.dimensionId) ?: return null
        val worldKey = ResourceKey.create(Registries.DIMENSION, identifier)
        return server.getLevel(worldKey)
    }

    /**
     * 只查詢桌子結構附近並以同步 UUID／持有玩家精確篩選，避免掃描整個 dimension。回傳這位玩家目前
     * 那一組拼湊面板的所有 instance（見 `MahjongTileSelectionConfirmEntity` 類別 KDoc）。
     *
     * @param world 要搜尋的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param matchId 面板所屬場次。
     * @param controllerPos controller 方塊位置。
     * @param holderId 持有這組面板的玩家 UUID。
     * @return 指定玩家在這一場持有的面板 entity。
     */
    private fun findManagedPanelsForHolder(
        world: ServerLevel,
        tableId: Uuid,
        matchId: Uuid,
        controllerPos: BlockPos,
        holderId: Uuid,
    ): List<MahjongTileSelectionConfirmEntity> = world.getEntitiesOfClass(
        MahjongTileSelectionConfirmEntity::class.java,
        searchBox(controllerPos),
    ) { panel -> panel.managedTableId == tableId }
        .let { panels -> ManagedEntityOwnership.scopeToMatch(world, panels, tableId, matchId, MahjongTileSelectionConfirmEntity::managedMatchId) }
        .filter { panel -> panel.holderId == holderId }

    /**
     * 只查詢桌子結構附近並以同步 UUID 精確篩選（任何持有者），避免掃描整個 dimension。
     *
     * @param world 要搜尋的伺服器世界。
     * @param tableId 桌子 UUID。
     * @param matchId 場次。null 表示不分場次（只用在整張桌子的清除）。
     * @param controllerPos controller 方塊位置。
     * @return 該桌（該場次）所有持有者的面板 entity。
     */
    private fun findManagedPanels(
        world: ServerLevel,
        tableId: Uuid,
        matchId: Uuid?,
        controllerPos: BlockPos,
    ): List<MahjongTileSelectionConfirmEntity> = world.getEntitiesOfClass(
        MahjongTileSelectionConfirmEntity::class.java,
        searchBox(controllerPos),
    ) { panel -> panel.managedTableId == tableId }
        .let { panels -> ManagedEntityOwnership.scopeToMatch(world, panels, tableId, matchId, MahjongTileSelectionConfirmEntity::managedMatchId) }

    /**
     * 建立覆蓋桌上確認面板的搜尋範圍。
     *
     * @param pos 桌子 controller 方塊位置。
     * @return 面板 entity 查詢用的範圍。
     */
    private fun searchBox(pos: BlockPos) = AABB(pos).inflate(
        TableOverlayEntitySearch.HORIZONTAL_RADIUS,
        TableOverlayEntitySearch.VERTICAL_RADIUS,
        TableOverlayEntitySearch.HORIZONTAL_RADIUS,
    )

    /**
     * 將版本無關 table location 轉回 Minecraft 方塊座標。
     *
     * @return 對應的 Minecraft 方塊位置。
     */
    private fun TableLocation.toBlockPos(): BlockPos = BlockPos(x, y, z)
}
