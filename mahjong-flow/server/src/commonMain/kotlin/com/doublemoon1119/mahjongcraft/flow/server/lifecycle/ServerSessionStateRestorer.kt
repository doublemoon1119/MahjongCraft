package com.doublemoon1119.mahjongcraft.flow.server.lifecycle

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite
import kotlin.uuid.Uuid

/**
 * 從已載入的權威狀態重建單次伺服器工作階段使用的衍生索引與決策排程。
 *
 * @property stateStore 這個工作階段的權威儲存，讀檔時安裝權威狀態。
 * @property memberships 玩家唯一場地歸屬倉庫。
 * @property decisionTimerManager 對局決策計時器管理器。
 * @property decisionAvailabilityService 對局決策可用性同步服務。
 */
internal class ServerSessionStateRestorer(
    private val stateStore: AuthoritativeStateStore,
    private val memberships: PlayerMembershipRepository,
    private val decisionTimerManager: GameDecisionTimerManager,
    private val decisionAvailabilityService: GameDecisionAvailabilityService,
) {
    /**
     * 讀檔時安裝權威狀態並重建衍生狀態：先以 [AuthoritativeStateStore.load] 安裝到 [stateStore]（沿用它的階段限制，
     * 安裝失敗時不重建），再 [restore]。
     *
     * @param state 讀到的權威狀態快照。
     * @return 跨場地玩家歸屬衝突，見 [restore]。
     */
    suspend fun installLoadedState(state: AuthoritativeStateSnapshot): ServerSessionStateRestoreResult {
        stateStore.load(state)
        return restore(state)
    }

    /**
     * 依 [state] 完整取代目前的衍生狀態。
     *
     * - 同一玩家出現在不同場地時，保留各場地的權威狀態，但暫不建立該玩家的場地歸屬。該玩家的場地由他第一次互動時選擇。
     * - 每場對局重新排定決策計時與 AI。任何一場的重新排定失敗都讓這次恢復失敗，例外原樣往外傳，由呼叫端決定如何處理整次載入。
     *
     * @param state 已載入的權威狀態快照。
     * @return 跨場地玩家歸屬衝突。
     */
    @RawAuthoritativeWrite
    suspend fun restore(state: AuthoritativeStateSnapshot): ServerSessionStateRestoreResult {
        val (venueIdsByPlayerId, conflicts) = buildMemberships(state)

        decisionTimerManager.clearAll()
        memberships.replaceAll(venueIdsByPlayerId)
        state.games.values.forEach { game -> decisionAvailabilityService.reconcile(game.id) }
        return ServerSessionStateRestoreResult(conflicts)
    }

    /**
     * 建立無衝突的玩家唯一場地索引，並另外回報跨場地重複玩家。
     *
     * @param state 欲檢查的權威狀態快照。
     * @return 無衝突玩家索引及跨場地歸屬衝突清單。
     */
    private fun buildMemberships(
        state: AuthoritativeStateSnapshot,
    ): Pair<Map<Uuid, Uuid>, List<PlayerMembershipConflict>> {
        val venueIdsByPlayerId = mutableMapOf<Uuid, MutableSet<Uuid>>()

        fun add(playerId: Uuid, venueId: Uuid) {
            venueIdsByPlayerId.getOrPut(playerId) { mutableSetOf() }.add(venueId)
        }

        state.rooms.values.forEach { room -> room.humanPlayerIds.forEach { playerId -> add(playerId, room.id) } }
        state.games.values.forEach { game ->
            game.tableState.players.filterNot { game.isAi(it.id) }.forEach { player -> add(player.id, game.id) }
        }
        val conflicts = venueIdsByPlayerId
            .filterValues { it.size > 1 }
            .map { (playerId, venueIds) -> PlayerMembershipConflict(playerId, venueIds.toSet()) }
        val memberships = venueIdsByPlayerId
            .filterValues { it.size == 1 }
            .mapValues { (_, venueIds) -> venueIds.single() }
        return memberships to conflicts
    }
}
