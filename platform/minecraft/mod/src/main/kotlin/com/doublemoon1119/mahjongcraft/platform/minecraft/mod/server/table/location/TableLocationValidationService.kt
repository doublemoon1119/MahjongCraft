package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.findComplete
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.LocatedMahjongTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.dimensionId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toBlockPos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toTableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.nbt.unreadableReason
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableLifecycleService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.LocatedTablePresentationClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.OrphanedTableCleanupService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableCleanupQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropRefreshQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.TableSourceEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.keyId
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.DimensionChunkKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongPlayerAreaPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresenter
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel

/**
 * 在 tick 邊界後登記已載入桌子，並定點驗證已載入 chunk 的預期位置。
 *
 * - 方塊實體載入後的登記延到 tick 邊界，等存檔中的桌子 UUID 讀完。
 * - 玩家右鍵桌子時由 [ensureRegistered] 當場登記，剛放下、還沒輪到延後登記的桌子也能立即開啟房間畫面。
 *
 * @property locations 桌子位置與 revision 索引。
 * @property cleanupService 清理經延遲確認仍缺失的桌子。
 * @property cleanupQueue 依序執行權威清理，不讓主執行緒等待。
 * @property diceRollPresenter 清理骰子呈現。
 * @property tileWallPresenter 清理牌牆呈現。
 * @property playerAreaPresenter 清理所有正式管理中的牌，包含手牌、副露與牌河。
 * @property tablePropPresenter 清理桌面規則物件。
 * @property tablePropRefreshQueue 桌子載入後排入重新建立桌面規則物件的請求。
 * @property presentationClearer 清理暫時呈現與演出，並讓桌子的表演識別碼無效。
 * @property tableSources 登記與確認消失後更新桌子的來源狀態，登記後重建桌面。
 */
class TableLocationValidationService(
    private val locations: TableLocationRegistry,
    private val cleanupService: OrphanedTableCleanupService,
    private val cleanupQueue: TableCleanupQueue,
    private val diceRollPresenter: MahjongDiceRollPresenter,
    private val tileWallPresenter: MahjongTileWallPresenter,
    private val playerAreaPresenter: MahjongPlayerAreaPresenter,
    private val tablePropPresenter: TablePropPresenter,
    private val tablePropRefreshQueue: TablePropRefreshQueue,
    private val presentationClearer: LocatedTablePresentationClearer,
    private val tableSources: TableSourceEvents,
) {
    /** 回報相同 UUID 移動與位置驗證結果。 */
    private val logger = mahjongCraftLogger(TableLocationValidationService::class)

    /**
     * 判斷世界中這個區塊目前是否載入。測試在登記事件與開始 session 之前替換它，以控制區塊狀態，不需要建立真的區塊；
     * 正式執行不替換。
     */
    internal var isChunkLoaded: (ServerLevel, Int, Int) -> Boolean = { world, chunkX, chunkZ -> world.chunkSource.hasChunk(chunkX, chunkZ) }

    /** 判斷預期位置仍有索引中的桌子。測試以它代替讀取世界中的方塊；正式執行不替換。 */
    internal var hasExpectedTable: (ServerLevel, TableLocationEntry) -> Boolean = ::matchesExpectedTable

    /** 目前允許處理延遲工作的 server session。 */
    private var activeServer: MinecraftServer? = null

    /** 管理 chunk 載入後的延遲缺失確認。 */
    private val validationQueue = TableLocationValidationQueue<MinecraftServer, ServerLevel>()

    /** 下一個 tick 邊界才可處理的 BlockEntity 載入工作。 */
    private var nextTableLoads = mutableListOf<PendingTableLoad>()

    /** 本次 tick 邊界要處理的 BlockEntity 載入工作。 */
    private var readyTableLoads = mutableListOf<PendingTableLoad>()

    /**
     * 註冊 BlockEntity 載入、chunk 載入與 server tick 事件。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        // 載入事件只排入待驗證的佇列，在早期（權威資料載入前）也收；消費時再確認 session、區塊與桌子。
        val collecting = events.withEntryKind(WorldEntryKind.COLLECT)
        collecting.onBlockEntityLoad { blockEntity, world ->
            // 這時存檔資料還沒讀完，只看是不是控制點；資料是否可用留到 tick 邊界處理時判斷。
            if (blockEntity is MahjongTableController) nextTableLoads.add(PendingTableLoad(world, blockEntity.blockPos))
        }
        collecting.onChunkLoad { world, chunk ->
            validationQueue.enqueueChunk(world, chunk.pos.x, chunk.pos.z)
        }
        events.onServerTickEnd(::onEndServerTick)
    }

    /**
     * 啟用指定 server session 並保留啟動期間已排入的載入事件。
     *
     * @param server 要接收延遲位置驗證工作的伺服器 session。
     */
    fun startSession(server: MinecraftServer) {
        activeServer = server
        validationQueue.startSession(server)
        tablePropRefreshQueue.startSession(server)
        logger.debug("Started Mahjong table location validation for the current server session")
    }

    /** 停止處理並清除所有屬於舊 session 的延遲工作。 */
    fun stopSession() {
        val pendingRequestCount = nextTableLoads.size + readyTableLoads.size + validationQueue.pendingCount
        val oldServer = activeServer
        activeServer = null
        nextTableLoads.clear()
        readyTableLoads.clear()
        validationQueue.stopSession()
        oldServer?.let(tablePropRefreshQueue::stopSession)
        logger.debug("Stopped Mahjong table location validation and cleared {} pending request(s)", pendingRequestCount)
    }

    /** 在明確 tick 邊界處理上一輪工作，再把本輪事件移到下一輪。 */
    private fun onEndServerTick(server: MinecraftServer) {
        if (activeServer !== server) return

        readyTableLoads.forEach(::processTableLoad)
        validationQueue.advance(
            session = server,
            isChunkUsable = ::isUsable,
            entriesForChunk = ::entriesForChunk,
            isEntryCurrent = { entry -> locations.get(entry.tableId) === entry },
            matchesExpectedTable = hasExpectedTable,
            cleanup = { entry -> cleanupMissing(server, entry) },
        )

        readyTableLoads = nextTableLoads.also { nextTableLoads = mutableListOf() }
    }

    /**
     * 在 BlockEntity NBT 完成載入後登記目前 UUID 與位置。
     *
     * @param request 已完成載入事件所記錄的世界與位置。
     */
    private fun processTableLoad(request: PendingTableLoad) {
        if (!isUsable(request.world, request.pos.x shr 4, request.pos.z shr 4)) return
        (request.world.getBlockEntity(request.pos) as? MahjongTableController)?.mahjongTableState?.unreadableReason?.let { reason ->
            logger.error(
                "Mahjong table at {} in {} has unreadable data ({}); it stays out of matches and keeps its data unchanged",
                request.pos,
                request.world.dimension().keyId,
                reason,
            )
            return
        }
        val table = MahjongTableLookup.find(request.world, request.pos) ?: return
        register(request.world, table)
    }

    /**
     * 確保被右鍵的桌子已以目前位置登記，不等延後的登記。
     *
     * - 已以相同位置登記、沒有記為消失，而且桌子來源仍追蹤這個位置項目時不做任何事。
     * - 不屬於目前 server session 時不登記，與延後登記相同。
     *
     * @param world 桌子所在世界。
     * @param table 被右鍵的桌子控制點。
     */
    internal fun ensureRegistered(world: ServerLevel, table: LocatedMahjongTable) {
        if (world.server !== activeServer) return
        val current = locations.get(table.tableId)
        if (current?.location == world.toTableLocation(table.pos) && !locations.isLost(current) && tableSources.tracks(current)) return
        register(world, table)
    }

    /**
     * 以桌子目前位置登記 UUID，位置改變時記錄移動並重新整理桌面物件。
     *
     * @param world 桌子所在世界。
     * @param table 已讀完 UUID 的桌子控制點。
     */
    private fun register(world: ServerLevel, table: LocatedMahjongTable) {
        val location = world.toTableLocation(table.pos)
        val previous = locations.get(table.tableId)
        val current = locations.put(table.tableId, location)
        if (previous != null && previous.location != current.location) {
            logger.info(
                "Updated Mahjong table {} location from {} to {}",
                table.tableId,
                previous.location,
                current.location,
            )
        }
        activeServer?.let { server ->
            tableSources.onRegistered(server, current)
            tablePropRefreshQueue.enqueue(server, table.tableId)
        }
    }

    /**
     * 取得指定 chunk 的目前位置索引。
     *
     * @param world chunk 所在世界。
     * @param chunkX chunk X 座標。
     * @param chunkZ chunk Z 座標。
     * @return 位於該維度與 chunk 的桌子索引項目。
     */
    private fun entriesForChunk(world: ServerLevel, chunkX: Int, chunkZ: Int): Collection<TableLocationEntry> {
        val key = DimensionChunkKey(world.dimensionId, chunkX, chunkZ)
        return locations.getByChunk(key)
    }

    /**
     * 第二次確認仍缺失後套用 orphan cleanup。
     *
     * - 這條路徑（chunk 重新載入後驗證失敗，例如伺服器崩潰重啟後桌子方塊本身出問題）與
     *   [TableLifecycleService.onBlockReplaced] 是兩條獨立的桌子消失偵測，都代表這張桌子的 3D 呈現不該再存在。
     * - 清除順序比照 `onBlockReplaced`：先清掉 presenter 管理的 entity（骰子、牌牆、手牌區含摸牌位與副露、規則桌面物件、牌河），
     *   再清權威 Room／Game 狀態。只清權威狀態會讓已經生成的麻將牌 entity 失去權威資料，永遠留在世界存檔裡。
     * - 暫時呈現（結算面板、慶祝特效等）也在這裡清除，並移除桌子的全部表演識別碼，權威清理留下對局時也一樣。
     * - presenter 清除在主執行緒當場完成。權威清理排入 [cleanupQueue] 後立即返回，不在主執行緒等待權威狀態的鎖。
     *
     * @param server 確認缺失的伺服器 session。
     * @param entry 第二次確認後仍缺失的位置索引項目。
     */
    private fun cleanupMissing(server: MinecraftServer, entry: TableLocationEntry) {
        logger.debug(
            "Confirmed missing Mahjong table {} at {}; applying orphan cleanup",
            entry.tableId,
            entry.location,
        )
        locations.markLost(entry)
        tableSources.onLost(entry)
        val removedDiceCount = diceRollPresenter.clear(entry.tableId, entry.location)
        val removedWallTileCount = tileWallPresenter.clearTable(entry.tableId, entry.location)
        val removedPlayerAreaTileCount = playerAreaPresenter.clearTable(entry.tableId, entry.location)
        val removedTablePropCount = tablePropPresenter.clearTable(entry.tableId, entry.location)
        presentationClearer.clear(server, entry.tableId, entry.location, tableGone = true)
        logger.debug(
            "Removed {} managed dice, {} managed wall tiles, {} managed player area tiles and {} managed table props for missing Mahjong table {}",
            removedDiceCount,
            removedWallTileCount,
            removedPlayerAreaTileCount,
            removedTablePropCount,
            entry.tableId,
        )
        cleanupQueue.submit(tableId = entry.tableId, description = "missing table ${entry.tableId}") {
            cleanupService.cleanupMissing(entry)
        }
    }

    /**
     * 確認 request 仍屬於目前 session 且 chunk 仍已載入。
     *
     * @param world chunk 所在世界。
     * @param chunkX chunk X 座標。
     * @param chunkZ chunk Z 座標。
     * @return 世界仍屬於作用中的伺服器且 chunk 已載入時為 true。
     */
    private fun isUsable(world: ServerLevel, chunkX: Int, chunkZ: Int): Boolean = world.server === activeServer &&
        isChunkLoaded(world, chunkX, chunkZ)

    /**
     * 定點確認位置上是 UUID 符合索引的麻將桌控制點。內建桌另外確認整個結構完整。存檔資料讀不懂的控制點無法確認 UUID，一律當成仍在。
     *
     * @param world 預期桌子所在世界。
     * @param entry 位置索引中的桌子 UUID 與座標。
     * @return 指定位置為 UUID 相符的麻將桌且內建桌結構完整，或是資料讀不懂的控制點時為 true。
     */
    private fun matchesExpectedTable(world: ServerLevel, entry: TableLocationEntry): Boolean {
        val location: TableLocation = entry.location
        val pos = location.toBlockPos()
        if (MahjongTableLookup.isUnreadable(world, pos)) return true
        if (MahjongTableLookup.find(world, pos, entry.tableId) == null) return false
        val complete = MahjongTableLookup.findComplete(world, pos, entry.tableId) != null
        if (!complete) logger.warn("Found incomplete Mahjong table {} at {}", entry.tableId, entry.location)
        return complete
    }

    /**
     * 尚待 BlockEntity NBT 完成載入的位置。
     *
     * @property world BlockEntity 所在世界。
     * @property pos BlockEntity 所在座標。
     */
    private data class PendingTableLoad(
        val world: ServerLevel,
        val pos: BlockPos,
    )
}
