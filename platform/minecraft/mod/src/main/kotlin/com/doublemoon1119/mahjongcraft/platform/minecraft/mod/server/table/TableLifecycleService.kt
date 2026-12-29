package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.TableBreakPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.allowsTableBreak
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.TableControllerRef
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.dimensionId
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toTableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TableEndListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.OrphanedTableCleanupResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.OrphanedTableCleanupService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableCleanupQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableWorldEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location.TableBlockLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.TableSourceEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.block.state.BlockState
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 套用玩家破壞政策，並在成功破壞後清理桌子狀態。
 *
 * - 破壞與替換事件在伺服器主執行緒同步觸發：世界中的呈現當場清除，權威清理排入 [cleanupQueue] 後立即返回，
 *   不在主執行緒等待權威狀態的鎖。
 * - 同 UUID 的另一張桌子已登記在別處時，被移除的控制點是過期副本（只有複製類工具會造成）：只清除它在世界中的實體
 *   （[TableWorldEntities.clearStaleCopy]），不改位置索引、不排入權威清理，玩家也一律可以破壞它。
 *
 * @property store 讀取已發布的權威房間與對局狀態。
 * @property locations 查詢桌子位置索引。
 * @property tableEndListeners 牌桌移除後通知，清掉只屬於這桌的暫存設定。
 * @property cleanupService 執行缺失桌子的權威資料清理。
 * @property cleanupQueue 依序執行權威清理，不讓主執行緒等待。
 * @property configState 讀取目前破壞政策。
 * @property worldEntities 清除桌子在世界中的實體，以及只屬於過期副本的實體。
 * @property dataStatus 麻將資料無法讀取時拒絕玩家破壞桌子，並略過替換後的清理。
 * @property tableBlocks 玩家破壞判斷從世界讀取桌子方塊。
 * @property tableSources 桌子消失後讓場地不可用。
 */
class TableLifecycleService internal constructor(
    private val store: AuthoritativeStateStore,
    private val locations: TableLocationRegistry,
    private val tableEndListeners: TableEndListeners,
    private val cleanupService: OrphanedTableCleanupService,
    private val cleanupQueue: TableCleanupQueue,
    private val configState: MinecraftServerConfigState,
    private val worldEntities: TableWorldEntities,
    private val dataStatus: MahjongDataStatus,
    private val tableBlocks: TableBlockLookup,
    private val tableSources: TableSourceEvents,
) {
    /** 記錄麻將桌破壞政策判斷與清理入口。 */
    private val logger = mahjongCraftLogger(TableLifecycleService::class)

    /** 已允許、還沒收到成功破壞事件的玩家破壞，記下破壞前找到的桌子。只在主執行緒存取。 */
    private val pendingBreaks = mutableMapOf<BreakAttempt, BrokenTable>()

    /**
     * 註冊玩家破壞方塊前後的事件。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onBeforePlayerBreakBlock { world, player, pos, state -> beforePlayerBreak(world, player, pos, state) }
        events.onAfterPlayerBreakBlock { world, player, pos, _, _ -> afterPlayerBreak(world, player.uuid.toKotlinUuid(), pos) }
        // 允許後沒有成功破壞（例如之後的監聽者否決、移除失敗）時不會有之後的事件，紀錄留到這一個 tick 結束。
        events.onServerTickEnd { pendingBreaks.clear() }
    }

    /**
     * 玩家破壞方塊之前判斷是否允許，允許時記下這次破壞的桌子。
     *
     * - 先丟棄同一次破壞（同一位玩家、世界與方塊位置）留下的舊紀錄，之後的破壞不會用到被否決或失敗的那一次。
     * - 麻將資料無法讀取時拒絕破壞桌子的任何組成方塊。
     *
     * @param world 方塊所在世界。
     * @param player 破壞的玩家。
     * @param pos 正在破壞的方塊座標。
     * @param state 該位置的方塊狀態。
     * @return 允許破壞時為 true。
     */
    internal fun beforePlayerBreak(world: ServerLevel, player: ServerPlayer, pos: BlockPos, state: BlockState): Boolean {
        val attempt = BreakAttempt(player.uuid.toKotlinUuid(), world.dimensionId, pos.immutable())
        pendingBreaks.remove(attempt)
        if (!tableBlocks.isTablePart(state)) return true
        if (dataStatus.rejectIfUnavailable(player)) return false
        val table = tableBlocks.controllerOf(world, pos, state)
        if (table == null) {
            logger.debug("Allowed removal of incomplete Mahjong table part at {} because its controller is missing", pos)
            return true
        }
        if (!canBreak(world, table)) return false
        pendingBreaks[attempt] = BrokenTable(table, world.toTableLocation(table.pos))
        return true
    }

    /**
     * 玩家成功破壞方塊後，對同一次破壞記下的桌子套用 [onPlayerBroken]。
     *
     * 那張桌子的控制點仍在（擴充的桌子缺一格仍然有效）時不做事；同位置換成別的桌子不算仍在。
     *
     * @param world 方塊所在世界。
     * @param playerId 破壞的玩家。
     * @param pos 被破壞的方塊座標。
     */
    internal fun afterPlayerBreak(world: ServerLevel, playerId: Uuid, pos: BlockPos) {
        val broken = pendingBreaks.remove(BreakAttempt(playerId, world.dimensionId, pos)) ?: return
        if (tableBlocks.isController(world, broken.table.pos, broken.table.tableId)) {
            logger.debug("Skipped player-broken cleanup for Mahjong table {} because its controller is still present", broken.table.tableId)
            return
        }
        onPlayerBroken(broken.table.tableId, broken.location)
    }

    /**
     * 玩家成功破壞後，當場記下目前的位置索引項目，再排入不受 orphan policy 保留選項影響的權威清理。
     *
     * - 清理只針對破壞當下的那個位置項目。排隊期間同一 UUID 的桌子重新登記時，清理會視為過期而不動新來源。
     * - 位置索引沒有這張桌子（例如替換清理已移除位置）或指向別處（被破壞的是過期副本）時不做事。
     *
     * @param tableId 玩家破壞的桌子 UUID。
     * @param location 被破壞的桌子控制方塊位置。
     */
    internal fun onPlayerBroken(tableId: Uuid, location: TableLocation) {
        val entry = locations.get(tableId)
        if (entry == null) {
            logger.debug(
                "Skipped player-broken cleanup for Mahjong table {} because block replacement already removed its location",
                tableId,
            )
            return
        }
        if (entry.location != location) {
            logger.info("Skipped player-broken cleanup for a stale copy of Mahjong table {} at {}; the table is at {}", tableId, location, entry.location)
            return
        }
        locations.markLost(entry)
        tableSources.onLost(entry)
        cleanupQueue.submit(tableId = tableId, description = "player-broken table $tableId") { cleanupPlayerBroken(entry) }
    }

    /**
     * 麻將桌控制方塊被移除（含玩家破壞）時，當場清除世界中的呈現，並排入依 orphan policy 進行的權威清理。
     *
     * - 麻將資料無法讀取時不清理也不登記位置：已保存的房間或對局留待下一次 session，由位置驗證發現桌子已不存在後處理。
     * - 被移除的是過期副本時只清除它的實體，見類別說明。
     *
     * @param world 被替換方塊所在世界。
     * @param table 被替換的桌子控制點。
     */
    internal fun onBlockReplaced(world: ServerLevel, table: TableControllerRef) {
        val tableId = table.tableId
        if (!dataStatus.isMahjongAvailable) {
            logger.warn("Mahjong table {} was removed while mahjong data is unavailable; its saved state is left for the next session", tableId)
            return
        }
        val tableLocation = world.toTableLocation(table.pos)
        worldEntities.currentElsewhere(world, table.pos, locations.get(tableId)?.location)?.let { current ->
            val removed = worldEntities.clearStaleCopy(world, tableId, table.pos, current)
            logger.info("Cleared {} world entities of a stale copy of Mahjong table {} at {}; the table is at {}", removed, tableId, tableLocation, current)
            return
        }
        val removedEntityCount = worldEntities.clear(world, tableId, table.pos)
        // 已在這個位置的項目沿用（可能已因同一次移除記為消失），沒有時才登記；之後記為消失。
        val entry = locations.get(tableId)?.takeIf { it.location == tableLocation } ?: locations.put(tableId, tableLocation)
        locations.markLost(entry)
        tableSources.onLost(entry)
        cleanupQueue.submit(tableId = tableId, description = "replaced table $tableId") {
            val result = cleanupService.cleanupMissing(entry)
            logger.debug("Handled replaced Mahjong table {} with cleanup result {}", tableId, result)
        }
        logger.debug("Cleared replaced Mahjong table {}: removed {} world entities", tableId, removedEntityCount)
    }

    /**
     * 判斷玩家能否依目前政策破壞這張桌子。過期副本一律允許。
     *
     * @param world 桌子所在世界。
     * @param table 要破壞的桌子控制點。
     * @return 允許破壞時為 true。
     */
    private fun canBreak(world: ServerLevel, table: TableControllerRef): Boolean {
        val current = locations.get(table.tableId)?.location
        if (worldEntities.currentElsewhere(world, table.pos, current) != null) return true
        return isBreakAllowed(table.tableId)
    }

    /**
     * 依已發布的 Room／Game 與最新 [TableBreakPolicy] 判斷玩家能否破壞桌子，不等待權威狀態的鎖。
     *
     * @param tableId 要判斷的桌子 UUID。
     * @return 依狀態與政策決定是否允許破壞。
     */
    internal fun isBreakAllowed(tableId: Uuid): Boolean {
        val state = store.state.value
        val hasRoom = state.rooms.containsKey(tableId)
        val hasGame = state.games.containsKey(tableId)
        val policy = configState.current.tableBreakPolicy
        val allowed = policy.allowsTableBreak(hasRoom, hasGame)
        logger.debug("Mahjong table {} break allowed={} by policy {}", tableId, allowed, policy)
        return allowed
    }

    /**
     * 對玩家破壞當下的位置索引項目執行清理。清理未過期時通知 [tableEndListeners]。
     *
     * @param entry 玩家破壞當下觀察到的位置索引項目。
     * @return 清理結果。位置索引已不再是同一個項目時為 [OrphanedTableCleanupResult.STALE_REQUEST]。移除對局時提交通知丟出的
     *   嚴重錯誤，在清理與牌桌結束通知完成後才丟出，見 [deferringCommitFailures]。
     */
    internal suspend fun cleanupPlayerBroken(entry: TableLocationEntry): OrphanedTableCleanupResult = deferringCommitFailures {
        val result = cleanupService.cleanupPlayerBroken(entry)
        if (result != OrphanedTableCleanupResult.STALE_REQUEST) {
            tableEndListeners.notifyTableEnded(entry.tableId)
        }
        logger.debug("Handled player-broken Mahjong table {} with cleanup result {}", entry.tableId, result)
        result
    }

    /**
     * 一次玩家破壞。
     *
     * @property playerId 破壞的玩家。
     * @property dimensionId 方塊所在維度。
     * @property pos 被破壞的方塊座標。
     */
    private data class BreakAttempt(val playerId: Uuid, val dimensionId: String, val pos: BlockPos)

    /**
     * 破壞前找到的桌子。
     *
     * @property table 桌子控制點。
     * @property location 控制方塊的桌子位置，含維度。
     */
    private class BrokenTable(val table: TableControllerRef, val location: TableLocation)
}
