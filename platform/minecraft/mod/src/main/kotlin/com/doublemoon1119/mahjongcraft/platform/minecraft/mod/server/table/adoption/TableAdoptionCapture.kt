package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import com.doublemoon1119.mahjongcraft.format.persistence.state.TableStateSnapshotPersistenceCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.managedVenueOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.OutstandingVenueWork
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.TableSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.TableSourceRegistry
import net.minecraft.core.BlockPos
import net.minecraft.core.SectionPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.ChunkPos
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
 * @property contextResolver 解析桌子所在的世界。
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
    private val contextResolver: TableContextResolver,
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
        val world = contextResolver.resolveWorld(server, ready.entry.location) ?: return null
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
        val pos = BlockPos(ready.entry.location.x, ready.entry.location.y, ready.entry.location.z)
        val table = MahjongTableLookup.find(world, pos, tableId) ?: return null
        if (!entitiesLoaded(world, pos)) return null
        return TableAdoptionRecord(entry = ready.entry, facing = table.facing, stamp = stamp, cohort = cohortOf(world, tableId, pos, stamp), presented = presented)
    }

    /** 搜尋範圍與保存名單的常數。 */
    companion object {
        /** 保存名單與接手判斷的搜尋半徑，與一次性演出的清除範圍相同。 */
        const val SEARCH_RADIUS: Double = 32.0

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
         * 桌子搜尋範圍內的全部實體。
         *
         * @param world 桌子所在的世界。
         * @param pos 控制方塊位置。
         * @return 實體。
         */
        fun entitiesNear(world: ServerLevel, pos: BlockPos): List<Entity> = world.getEntitiesOfClass(Entity::class.java, AABB(pos).inflate(SEARCH_RADIUS)) { true }

        /**
         * 桌子搜尋範圍內每個區塊的實體都已載入。
         *
         * @param world 桌子所在的世界。
         * @param pos 控制方塊位置。
         * @return 都已載入時為 true。
         */
        fun entitiesLoaded(world: ServerLevel, pos: BlockPos): Boolean {
            val bounds = AABB(pos).inflate(SEARCH_RADIUS)
            val minX = SectionPos.blockToSectionCoord(bounds.minX)
            val maxX = SectionPos.blockToSectionCoord(bounds.maxX)
            val minZ = SectionPos.blockToSectionCoord(bounds.minZ)
            val maxZ = SectionPos.blockToSectionCoord(bounds.maxZ)
            return (minX..maxX).all { x -> (minZ..maxZ).all { z -> world.areEntitiesLoaded(ChunkPos.asLong(x, z)) } }
        }

        /**
         * 實體帶的重建標記。
         *
         * @param entity 實體。
         * @return 以 [TableActivations.STAMP_PREFIX] 開頭的標記。
         */
        fun activationStamps(entity: Entity): List<String> = entity.tags.filter { it.startsWith(TableActivations.STAMP_PREFIX) }
    }
}
