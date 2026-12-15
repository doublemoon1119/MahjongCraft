package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.OrphanedVenueRemoval
import com.doublemoon1119.mahjongcraft.flow.server.state.OrphanedVenueRemovalScope
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.flow.server.state.releaseRemovedVenueMemberships
import com.doublemoon1119.mahjongcraft.flow.server.state.removeOrphanedVenue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.MinecraftMatchAbortReasonIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.OrphanedTablePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import kotlin.uuid.Uuid

/**
 * 依伺服器政策清除缺失桌子的權威狀態、衍生狀態與位置索引。
 *
 * @property store Room、Game 與歷史事實的權威交易儲存。
 * @property memberships 玩家與桌子之間的佔用關係儲存。
 * @property locations 桌子位置與 revision 的索引。
 * @property configState 提供目前缺失桌子清理政策的伺服器設定狀態。
 * @property removalNotifier 清理前捕捉接收者，清理後安排桌級失效通知。
 * @property restoreDebts 欠桌面物件重擺的桌子；位置刪除時還清這張桌子的債務。
 * @property presentation 移除對局後清除被移除的那一場留下的呈現資源。
 */
class OrphanedTableCleanupService(
    private val store: AuthoritativeStateStore,
    private val memberships: PlayerMembershipRepository,
    private val locations: TableLocationRegistry,
    private val configState: MinecraftServerConfigState,
    private val removalNotifier: TableRemovalNotifier,
    private val restoreDebts: TablePropRestoreDebts,
    private val presentation: GamePresentationPublisher,
) {
    /** 用於記錄缺失桌子與實際採取的清理政策。 */
    private val logger = mahjongCraftLogger(OrphanedTableCleanupService::class)

    /**
     * 依目前有效設定的 orphan policy 處理已確認缺失的桌子。
     *
     * @param entry 確認缺失時觀察到的位置索引項目。索引已不再是同一個項目時視為過期請求。
     * @return 實際採取的清理結果。
     */
    suspend fun cleanupMissing(entry: TableLocationEntry): OrphanedTableCleanupResult = cleanup(
        entry = entry,
        policy = configState.current.orphanedTablePolicy,
        abortReasonId = MinecraftMatchAbortReasonIds.TABLE_MISSING,
    )

    /**
     * 玩家政策已允許破壞時，移除該桌子的任何 Room／Game。
     *
     * @param entry 玩家破壞時觀察到的位置索引項目。索引已不再是同一個項目時視為過期請求。
     * @return 實際採取的清理結果。
     */
    suspend fun cleanupPlayerBroken(entry: TableLocationEntry): OrphanedTableCleanupResult = cleanup(
        entry = entry,
        policy = OrphanedTablePolicy.REMOVE_ALL,
        abortReasonId = MinecraftMatchAbortReasonIds.TABLE_BROKEN_BY_PLAYER,
    )

    /**
     * 依指定政策原子移除權威狀態，再清除所有衍生資料與位置。
     *
     * 每個步驟都以物件身分比對位置索引：同一桌在請求建立後重新登記時，revision 可能從頭計算而與舊值相同，
     * 只有仍是同一個 [TableLocationEntry] 才代表請求針對的來源仍然存在。
     *
     * @param entry 清理請求建立時觀察到的位置索引項目。
     * @param policy 本次清理採用的 orphan table 政策。
     * @param abortReasonId 移除未完成對局時寫入的中途終止原因 ID。
     * @return 實際採取的清理結果。移除對局時提交通知丟出的嚴重錯誤，在位置與成員清理完成後才丟出，
     *   見 [deferringCommitFailures]。
     */
    private suspend fun cleanup(
        entry: TableLocationEntry,
        policy: OrphanedTablePolicy,
        abortReasonId: String,
    ): OrphanedTableCleanupResult = deferringCommitFailures {
        cleanupWithin(entry = entry, policy = policy, abortReasonId = abortReasonId)
    }

    /**
     * 移除權威狀態並清除衍生資料與位置。參數與結果見 [cleanup]。
     *
     * @param entry 清理請求建立時觀察到的位置索引項目。
     * @param policy 本次清理採用的 orphan table 政策。
     * @param abortReasonId 移除未完成對局時寫入的中途終止原因 ID。
     * @return 實際採取的清理結果。
     */
    private suspend fun cleanupWithin(
        entry: TableLocationEntry,
        policy: OrphanedTablePolicy,
        abortReasonId: String,
    ): OrphanedTableCleanupResult {
        val tableId = entry.tableId
        if (locations.get(tableId) !== entry) return OrphanedTableCleanupResult.STALE_REQUEST

        val notification = removalNotifier.capture(tableId)
        if (notification != null && notification.ticket.entry !== entry) return OrphanedTableCleanupResult.STALE_REQUEST

        val isSourceCurrent = { locations.get(tableId) === entry && (notification == null || removalNotifier.isCurrent(notification)) }
        val scope = when (policy) {
            OrphanedTablePolicy.KEEP_AND_WARN -> OrphanedVenueRemovalScope.NONE
            OrphanedTablePolicy.REMOVE_WAITING_ROOM -> OrphanedVenueRemovalScope.WAITING_ROOM
            OrphanedTablePolicy.REMOVE_ALL -> OrphanedVenueRemovalScope.ALL
        }
        val decision = CleanupDecision.of(store.removeOrphanedVenue(tableId, scope, abortReasonId, presentation, isSourceCurrent))

        if (decision.result == OrphanedTableCleanupResult.STALE_REQUEST) return decision.result
        if (decision.result == OrphanedTableCleanupResult.RETAINED) {
            logger.info(
                "Retained orphaned Mahjong table state {} at {} because policy is {}",
                tableId,
                entry.location,
                policy,
            )
            return decision.result
        }

        if (locations.get(tableId) !== entry ||
            (notification != null && !removalNotifier.beginRemoval(notification))
        ) {
            return OrphanedTableCleanupResult.STALE_REQUEST
        }
        var notificationScheduled = false
        try {
            if (!memberships.releaseRemovedVenueMemberships(store, tableId, decision.playerIds, isSourceCurrent)) return OrphanedTableCleanupResult.STALE_REQUEST
            val current = store.state.value
            val isStillValid = tableId !in current.rooms && tableId !in current.games && isSourceCurrent()
            // 刪除位置與確定移除在同一次主執行緒執行內完成；位置沒有實際刪除時不確定移除。
            if (!isStillValid || !locations.remove(tableId, entry.revision)) return OrphanedTableCleanupResult.STALE_REQUEST
            restoreDebts.settleTable(tableId)
            notification?.let { removalNotifier.completeRemoval(it, decision.humanPlayerIds) }
            notificationScheduled = true
            if (decision.result == OrphanedTableCleanupResult.REMOVED_LOCATION) {
                logger.debug("Removed stale Mahjong table location {} at {}", tableId, entry.location)
            } else {
                logger.info(
                    "Cleaned orphaned Mahjong table {} at {} with result {}",
                    tableId,
                    entry.location,
                    decision.result,
                )
            }
            return decision.result
        } finally {
            if (!notificationScheduled && notification != null) removalNotifier.cancelRemoval(notification)
        }
    }

    /**
     * 權威狀態交易後需要清除的衍生資料。
     *
     * @property result 對外回報的清理結果。
     * @property playerIds 需要釋放 membership 的玩家。
     * @property humanPlayerIds 交易移除的房間或對局中的真人，也是移除通知的額外收件者。
     */
    private data class CleanupDecision(
        val result: OrphanedTableCleanupResult,
        val playerIds: Set<Uuid>,
        val humanPlayerIds: Set<Uuid>,
    ) {
        /** 由權威內容的移除結果建立清理決策。 */
        companion object {
            /**
             * 對應權威內容的移除結果。
             *
             * @param removal 移除結果。
             * @return 清理決策。
             */
            fun of(removal: OrphanedVenueRemoval): CleanupDecision = when (removal) {
                OrphanedVenueRemoval.Stale -> CleanupDecision(OrphanedTableCleanupResult.STALE_REQUEST, emptySet(), emptySet())
                OrphanedVenueRemoval.Retained -> CleanupDecision(OrphanedTableCleanupResult.RETAINED, emptySet(), emptySet())
                OrphanedVenueRemoval.Empty -> CleanupDecision(OrphanedTableCleanupResult.REMOVED_LOCATION, emptySet(), emptySet())
                is OrphanedVenueRemoval.Removed -> CleanupDecision(
                    result = if (removal.game) OrphanedTableCleanupResult.REMOVED_GAME else OrphanedTableCleanupResult.REMOVED_ROOM,
                    playerIds = removal.playerIds,
                    humanPlayerIds = removal.humanPlayerIds,
                )
            }
        }
    }
}
