package com.doublemoon1119.mahjongcraft.flow.client.automatic

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerAutomaticControlSnapshot
import kotlin.uuid.Uuid

/**
 * 保存本地玩家本局自動操作的暫存權威資料。
 *
 * 這份資料只存在目前用戶端執行期間，不會寫入設定檔。伺服器重新提供快照時，呼叫端應以
 * [applySnapshot] 套用。這裡不執行任何遊戲動作，也不判斷畫面或輸入狀態。
 */
class ClientAutomaticControlStateStore {
    /** 最後接受的權威快照。尚未同步或已清除時為 null。 */
    private var currentSnapshot: PlayerAutomaticControlSnapshot? = null

    /** 等待伺服器回覆的單一更新請求。 */
    private var currentPendingRequest: AutomaticControlUpdateRequest? = null

    /** 本地狀態變更通知序號，清除資料時不歸零。 */
    private var notificationRevision: Long = 0L

    /** 目前最後一份被接受的個人權威快照。 */
    fun snapshot(): PlayerAutomaticControlSnapshot? = currentSnapshot

    /** 目前等待伺服器回覆的請求。此 store 同時最多保留一筆。 */
    fun pendingRequest(): AutomaticControlUpdateRequest? = currentPendingRequest

    /** 目前狀態的本地通知序號。任何可觀察狀態變更都會遞增，清除後不會回退。 */
    fun notificationRevision(): Long = notificationRevision

    /**
     * 尚無等待中請求時保存新請求，避免取代仍待確認的更新。
     *
     * @param request 要等待伺服器確認的請求。
     * @return 成功保存時為 true。已有等待中請求時為 false。
     */
    fun trySetPendingRequest(request: AutomaticControlUpdateRequest): Boolean {
        if (currentPendingRequest != null) return false
        currentPendingRequest = request
        notificationRevision += 1L
        return true
    }

    /**
     * 送出失敗時移除識別碼相符的等待中請求。其他請求不受影響。
     *
     * @param requestId 送出失敗的請求識別碼。
     * @return 找到並移除相符請求時為 true。
     */
    fun discardPendingRequest(requestId: Uuid): Boolean {
        if (currentPendingRequest?.requestId != requestId) return false
        currentPendingRequest = null
        notificationRevision += 1L
        return true
    }

    /**
     * 套用觀察者視圖帶來的權威快照。
     *
     * 同一桌同一場只接受較新的 revision，或 revision 相同但規則強制打開的控制改變的快照（例如和牌後被鎖住）。
     * 不同桌或不同場代表新的生命週期，取代舊快照並丟棄不屬於它的等待中請求，即使 revision 較小也一樣。
     * 回傳值表示快照是否真的改變了 store。
     *
     * @param snapshot 新收到的權威快照。
     * @return 快照被接受並更新暫存狀態時為 true。
     */
    fun applySnapshot(snapshot: PlayerAutomaticControlSnapshot): Boolean {
        val previous = currentSnapshot
        if (previous != null && previous.isSameMatch(snapshot) && !snapshot.supersedes(previous)) return false
        val pending = currentPendingRequest
        if (pending != null && (pending.gameId != snapshot.gameId || pending.matchId != snapshot.matchId)) currentPendingRequest = null
        currentSnapshot = snapshot
        notificationRevision += 1L
        return true
    }

    /**
     * 套用請求回覆附帶的權威快照。只在它與目前快照屬於同一桌同一場、而且較新時套用（見 [applySnapshot]）；
     * 生命週期只由觀察者視圖切換。
     *
     * @param snapshot 回覆附帶的快照。
     * @return 快照被接受並更新暫存狀態時為 true。
     */
    fun applyReplySnapshot(snapshot: PlayerAutomaticControlSnapshot): Boolean {
        val previous = currentSnapshot ?: return false
        if (!previous.isSameMatch(snapshot) || !snapshot.supersedes(previous)) return false
        currentSnapshot = snapshot
        notificationRevision += 1L
        return true
    }

    /**
     * 套用更新結果。只有結果的請求識別碼與對局識別碼都符合等待中請求時，才會清除該請求。
     * 若結果附帶快照，依 [applyReplySnapshot] 的規則套用。
     *
     * @param result 伺服器回覆的更新結果。
     * @return 結果與等待中請求相符並完成處理時為 true。
     */
    fun applyResult(result: AutomaticControlUpdateResult): Boolean {
        val pending = currentPendingRequest
        if (pending?.requestId != result.requestId || pending.gameId != result.gameId) return false
        currentPendingRequest = null
        result.snapshot?.let(::applyReplySnapshot)
        notificationRevision += 1L
        return true
    }

    /** 清除本局快照與未完成請求。本地通知序號刻意保留，以維持單調性。 */
    fun clear() {
        if (currentSnapshot == null && currentPendingRequest == null) return
        currentSnapshot = null
        currentPendingRequest = null
        notificationRevision += 1L
    }

    /**
     * 清除指定桌子的自動操作快照與待確認要求。其他桌子的狀態不受影響。
     *
     * @param tableId 已移除的桌子／對局 UUID。
     */
    fun clearTable(tableId: Uuid) {
        val removed = currentSnapshot?.gameId == tableId || currentPendingRequest?.gameId == tableId
        if (!removed) return
        if (currentSnapshot?.gameId == tableId) currentSnapshot = null
        if (currentPendingRequest?.gameId == tableId) currentPendingRequest = null
        notificationRevision += 1L
    }

    /** 兩份快照是否屬於同一桌的同一場。 */
    private fun PlayerAutomaticControlSnapshot.isSameMatch(other: PlayerAutomaticControlSnapshot): Boolean = gameId == other.gameId && matchId == other.matchId
}

/**
 * 同一場的快照是否比 [previous] 新：revision 較大，或 revision 相同但規則強制打開的控制不同。
 *
 * @param previous 目前採用的快照。
 * @return 應取代 [previous] 時為 true。
 */
internal fun PlayerAutomaticControlSnapshot.supersedes(previous: PlayerAutomaticControlSnapshot): Boolean = revision > previous.revision || (revision == previous.revision && forcedControlIds != previous.forcedControlIds)
