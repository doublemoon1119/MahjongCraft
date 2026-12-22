package com.doublemoon1119.mahjongcraft.flow.server.session

import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.releaseRemovedVenueMemberships
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.ServerSessionStateCleaner
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.ServerSessionStateRestoreResult
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.ServerSessionStateRestorer
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlin.uuid.Uuid

/**
 * 一個世界 session 的權威狀態、對局、房間與成員資格。
 *
 * 同時用到成員資格與對局或房間的元件從這裡取得全部，不另外取得各自的倉庫，所以一定屬於同一個 session。
 *
 * 讀入存檔、清除衍生狀態與釋放成員資格都要用同一個 session 的儲存與成員資格，所以只經由這個物件進行：恢復與清除元件
 * 在這裡以 [store] 與 [memberships] 建立，不另外傳入。其餘參數仍要來自同一個 session，所以平台從
 * [ServerSession.authority] 取得，不自行組裝。
 *
 * @property store 這個 session 的權威狀態儲存。
 * @property memberships 這個 session 的玩家成員資格。
 * @property games 這個 session 的對局倉庫，讀寫 [store] 中的對局。
 * @property rooms 這個 session 的房間倉庫，讀寫 [store] 中的房間。
 * @param decisionTimerManager 這個 session 的決策計時管理器。
 * @param decisionAvailabilityService 這個 session 的決策可用狀態同步。
 * @param offlineMatchPause 這個 session 的離線暫停。
 * @property aiStrategies 讀入存檔時確認每位 AI 的策略適用規則。
 */
class ServerSessionAuthority(
    val store: AuthoritativeStateStore,
    val memberships: PlayerMembershipRepository,
    val games: GameRepository,
    val rooms: RoomRepository,
    decisionTimerManager: GameDecisionTimerManager,
    decisionAvailabilityService: GameDecisionAvailabilityService,
    offlineMatchPause: OfflineMatchPause,
    private val aiStrategies: RoomAiStrategies,
) {
    private val restorer = ServerSessionStateRestorer(
        stateStore = store,
        memberships = memberships,
        decisionTimerManager = decisionTimerManager,
        decisionAvailabilityService = decisionAvailabilityService,
    )

    private val cleaner = ServerSessionStateCleaner(
        stateStore = store,
        membershipRepository = memberships,
        decisionTimerManager = decisionTimerManager,
        offlineMatchPause = offlineMatchPause,
    )

    /**
     * 把讀入的存檔裝進 [store]，再依它重建成員資格、決策計時與可用狀態。不適用規則的 AI 策略先換成規則的預設策略。
     *
     * @param state 從存檔讀入的權威狀態。
     * @return 重建時發現的成員資格衝突。
     */
    suspend fun installLoadedState(state: AuthoritativeStateSnapshot): ServerSessionStateRestoreResult = restorer.installLoadedState(aiStrategies.withUsableStrategies(state))

    /**
     * [store] 的場地寫入已關閉且清空時，清除這個 session 的衍生記憶體（成員資格、決策計時、離線暫停），不寫回存檔。
     *
     * @return 已清除時為 true；寫入尚未關閉或仍有進行中的寫入時為 false。
     */
    suspend fun clearDerivedStateIfDrained(): Boolean = cleaner.clearIfDrained()

    /**
     * 釋放已從 [store] 移除的場地上玩家的成員資格。每位玩家釋放前都確認場地仍不在 [store] 中且來源仍有效。
     *
     * @param venueId 已移除的場地。
     * @param playerIds 該場地原本的玩家。
     * @param isSourceCurrent 發起清理的來源是否仍有效。
     * @return 全部釋放時為 true；途中條件不再成立時為 false，之後的玩家不釋放。
     */
    suspend fun releaseRemovedVenueMemberships(venueId: Uuid, playerIds: Set<Uuid>, isSourceCurrent: () -> Boolean): Boolean = memberships.releaseRemovedVenueMemberships(
        store = store,
        venueId = venueId,
        playerIds = playerIds,
        isSourceCurrent = isSourceCurrent,
    )
}
