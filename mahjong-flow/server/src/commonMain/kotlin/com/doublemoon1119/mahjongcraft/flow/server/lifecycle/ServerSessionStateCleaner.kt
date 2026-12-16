package com.doublemoon1119.mahjongcraft.flow.server.lifecycle

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore

/**
 * 清除一個伺服器工作階段在權威狀態之外的衍生狀態：決策計時器、離線暫停紀錄與玩家場地歸屬。
 *
 * 權威狀態本身不在這裡清除，由權威儲存的退休結束；呼叫端在退休之後才清除這些衍生狀態。
 *
 * @property stateStore 確認場地寫入已關閉並排空。
 * @property membershipRepository 玩家場地歸屬倉庫。
 * @property decisionTimerManager 對局決策計時器管理器。
 * @property offlineMatchPause 全員離線暫停的計時紀錄。
 */
internal class ServerSessionStateCleaner(
    private val stateStore: AuthoritativeStateStore,
    private val membershipRepository: PlayerMembershipRepository,
    private val decisionTimerManager: GameDecisionTimerManager,
    private val offlineMatchPause: OfflineMatchPause,
) {
    /**
     * 場地寫入已關閉並排空時清除衍生狀態，不寫回存檔，見 [AuthoritativeStateStore.venueWritesClosedAndDrained]。
     * 其他情況不清除，衍生狀態隨世界作用域丟棄。
     *
     * @return 有清除時為 true。
     */
    suspend fun clearIfDrained(): Boolean {
        if (!stateStore.venueWritesClosedAndDrained) return false
        decisionTimerManager.clearAll()
        offlineMatchPause.clear()
        membershipRepository.clearAll()
        return true
    }
}
