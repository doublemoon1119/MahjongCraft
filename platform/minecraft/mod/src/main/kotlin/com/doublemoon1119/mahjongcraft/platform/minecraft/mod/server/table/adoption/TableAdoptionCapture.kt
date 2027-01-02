package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import com.doublemoon1119.mahjongcraft.format.persistence.state.TableStateSnapshotPersistenceCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toBlockPos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.OutstandingVenueWork
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state.TableSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state.TableSourceRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.worldOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.commandTags
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.packChunkPos
import net.minecraft.core.BlockPos
import net.minecraft.core.SectionPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.AABB
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 存檔時擷取各張桌子的桌面紀錄（[TableAdoptionRecord]）。只在伺服器主執行緒呼叫。
 *
 * - 可用的桌子只在「已安定」時寫入紀錄，否則不寫，讀檔後重建：
 *   - 場地沒有加入後還沒結算的呈現工作（[OutstandingVenueWork]），包括排隊中、執行中與等待遊戲時間的工作，
 *     其中也包括開局的各個項目；這次重建之後也沒有中斷的呈現（[OutstandingVenueWork.isIncomplete]）；
 *   - 場地有對局時，發布器最後呈現的是同一場、同一開局，而且桌況等於目前的權威桌況；
 *   - 桌子不欠桌面物件重擺（[TablePropRestoreDebts]）：欠債時桌上的物件可能是過時的擺法，接手會把它們當成正確的留下。
 * - 保存名單是桌子搜尋範圍（[SEARCH_RADIUS]）內、所屬場地是這張桌子、只帶目前標記的受管理實體。搜尋範圍有區塊的實體還沒載入時
 *   名單可能缺漏，不寫紀錄。
 * - 這次執行期還沒登記的桌子，讀檔得到的紀錄原樣寫回（[TableAdoptionCandidates.remaining]）。
 *
 * @property sources 桌子的來源狀態與重建標記。
 * @property candidates 讀檔後還沒判斷的紀錄。
 * @property outstanding 各場地還沒結算的呈現工作。
 * @property matchLookup 場地目前的對局。
 * @property presentedTables 發布器最後呈現的內容。
 * @property presentations 各場次的表演識別碼。
 * @property tableStateCodec 桌況的保存格式。
 * @property propRestoreDebts 欠桌面物件重擺的桌子。
 */
class TableAdoptionCapture(
    private val sources: TableSourceRegistry,
    private val candidates: TableAdoptionCandidates,
    private val outstanding: OutstandingVenueWork,
    private val matchLookup: PresentationMatchLookup,
    private val presentedTables: PresentedTables,
    private val presentations: ActiveTablePresentations,
    private val tableStateCodec: TableStateSnapshotPersistenceCodec,
    private val propRestoreDebts: TablePropRestoreDebts,
) {
    /** 記錄擷取失敗的桌子。 */
    private val logger = mahjongCraftLogger(TableAdoptionCapture::class)

    /**
     * 擷取目前全部的紀錄。
     *
     * @param server 目前的伺服器。
     * @return 可用而且已安定的桌子的紀錄，加上還沒登記的桌子讀檔得到的紀錄。
     */
    fun capture(server: MinecraftServer): List<TableAdoptionRecord> {
        val captured = sources.ready().mapNotNull { (tableId, ready) ->
            try {
                captureReady(server, tableId, ready)
            } catch (failure: Exception) {
                logger.warn("Could not record Mahjong table {} for reuse after a reload; it will be rebuilt", tableId, failure)
                null
            }
        }
        val capturedIds = captured.mapTo(HashSet()) { it.entry.tableId }
        val registered = sources.registeredVenues()
        return captured + candidates.remaining().filter { it.entry.tableId !in capturedIds && it.entry.tableId !in registered }
    }

    /**
     * 擷取一張可用的桌子。
     *
     * @param server 目前的伺服器。
     * @param tableId 桌子。
     * @param ready 桌子目前的來源狀態。
     * @return 紀錄。沒有安定、找不到世界或控制點時為 null。
     */
    private fun captureReady(server: MinecraftServer, tableId: Uuid, ready: TableSource.Ready): TableAdoptionRecord? {
        if (outstanding.has(tableId) || outstanding.isIncomplete(tableId) || propRestoreDebts.owes(tableId)) return null
        val stamp = sources.stamp(tableId) ?: return null
        val world = server.worldOf(ready.entry.location) ?: return null
        val game = matchLookup.currentGame(tableId)
        val presented = game?.let { current ->
            val table = presentedTables[tableId] ?: return null
            if (table.matchId != current.matchId || table.openingGeneration != current.openingGeneration || table.tableState != current.tableState) return null
            PresentedTableRecord(
                matchId = table.matchId,
                openingGeneration = table.openingGeneration,
                tableState = tableStateCodec.encode(table.tableState),
                arrangement = table.arrangement?.values?.toList(),
                presentationKey = presentations.existing(tableId, table.matchId),
            )
        }
        val pos = ready.entry.location.toBlockPos()
        val table = MahjongTableLookup.find(world, pos, tableId) ?: return null
        if (!entitiesLoaded(world, pos)) return null
        return TableAdoptionRecord(entry = ready.entry, facing = table.facing, stamp = stamp, cohort = cohortOf(world, tableId, pos, stamp), presented = presented)
    }

    /** 搜尋範圍與保存名單的常數。 */
    companion object {
        /** 保存名單與接手判斷的搜尋半徑，與一次性演出的清除範圍相同。 */
        const val SEARCH_RADIUS: Double = 32.0

        /** 查詢實體時，區塊比搜尋範圍多出的距離，與原版的實體查詢相同。 */
        internal const val SECTION_MARGIN: Double = 2.0

        /**
         * 桌子搜尋範圍內、所屬場地是 [tableId]、只帶 [stamp] 這個標記的受管理實體。
         *
         * @param world 桌子所在的世界。
         * @param tableId 桌子。
         * @param pos 控制方塊位置。
         * @param stamp 標記。
         * @return 實體 UUID。
         */
        fun cohortOf(world: ServerLevel, tableId: Uuid, pos: BlockPos, stamp: String): Set<Uuid> = entitiesNear(world, pos)
            .filter { entity -> managedVenueOf(entity) == tableId && activationStamps(entity) == listOf(stamp) }
            .mapTo(LinkedHashSet()) { it.uuid.toKotlinUuid() }

        /**
         * 桌子搜尋範圍內已載入的全部實體。
         *
         * 直接讀取實體區段，包含隱藏的區段。最後一位玩家離開後、世界關閉前，沒有其他東西保持載入的區塊已經隱藏，
         * 世界的實體查詢這時找不到它們。查詢的區塊比範圍多出 [SECTION_MARGIN]，實體可以存放在範圍外的區塊、碰撞箱卻伸進範圍。
         *
         * @param world 桌子所在的世界。
         * @param pos 控制方塊位置。
         * @return 實體。
         */
        fun entitiesNear(world: ServerLevel, pos: BlockPos): List<Entity> {
            val bounds = AABB(pos).inflate(SEARCH_RADIUS)
            return chunksIn(bounds.inflate(SECTION_MARGIN)).flatMap { chunk -> world.entityManager.sectionStorage.getExistingSectionsInChunk(chunk).toList() }
                .flatMap { section -> section.entities.toList() }
                .filter { it.boundingBox.intersects(bounds) }
        }

        /**
         * 桌子搜尋範圍內每個區塊的實體都已載入。
         *
         * @param world 桌子所在的世界。
         * @param pos 控制方塊位置。
         * @return 都已載入時為 true。
         */
        fun entitiesLoaded(world: ServerLevel, pos: BlockPos): Boolean = chunksIn(AABB(pos).inflate(SEARCH_RADIUS)).all(world::areEntitiesLoaded)

        /**
         * 一個範圍涵蓋的區塊。
         *
         * @param bounds 範圍。
         * @return 合併成一個數字的區塊座標。
         */
        internal fun chunksIn(bounds: AABB): List<Long> {
            val xs = SectionPos.blockToSectionCoord(bounds.minX)..SectionPos.blockToSectionCoord(bounds.maxX)
            val zs = SectionPos.blockToSectionCoord(bounds.minZ)..SectionPos.blockToSectionCoord(bounds.maxZ)
            return xs.flatMap { x -> zs.map { z -> packChunkPos(x, z) } }
        }

        /**
         * 實體帶的重建標記。
         *
         * @param entity 實體。
         * @return 以 [TableActivations.STAMP_PREFIX] 開頭的標記。
         */
        fun activationStamps(entity: Entity): List<String> = entity.commandTags.filter { it.startsWith(TableActivations.STAMP_PREFIX) }
    }
}
