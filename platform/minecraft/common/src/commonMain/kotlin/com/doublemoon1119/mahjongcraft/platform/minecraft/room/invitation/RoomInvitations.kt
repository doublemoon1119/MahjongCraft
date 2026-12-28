package com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation

import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 目前有效的房間邀請。
 *
 * - 只存在記憶體，伺服器重新啟動後全部失效。
 * - 不保留座位，房間能不能加入由使用邀請時的房間狀態決定。
 * - 只在伺服器主執行緒使用。
 *
 * @property clock 計算有效時間與再次邀請間隔的時鐘。
 */
class RoomInvitations(private val clock: MonotonicClock) {
    /** 以識別碼索引的邀請。 */
    private val invitations = mutableMapOf<Uuid, RoomInvitation>()

    /** 房主與被邀請者各自最近一次發出邀請的時間。 */
    private val issuedAt = mutableMapOf<Pair<Uuid, Uuid>, Duration>()

    /**
     * 發出邀請。同一個房間實例對同一位玩家再次邀請時沿用原本的識別碼並重新計時，聊天欄中較早的按鈕仍然有效。
     *
     * @param hostId 發出邀請的房主。
     * @param invitedPlayerId 被邀請的玩家。
     * @param tableId 房間所在的麻將桌。
     * @param roomInstanceId 目前的房間實例。
     * @return 有效的邀請。距離上一次邀請這位玩家還不到 [REPEAT_INTERVAL] 時為 null。
     */
    fun issue(hostId: Uuid, invitedPlayerId: Uuid, tableId: Uuid, roomInstanceId: Uuid): RoomInvitation? {
        if (wasInvitedRecently(hostId, invitedPlayerId)) return null
        val now = clock.now()
        val previous = invitations.values.firstOrNull {
            it.hostId == hostId && it.invitedPlayerId == invitedPlayerId && it.tableId == tableId && it.roomInstanceId == roomInstanceId
        }
        val invitation = RoomInvitation(
            id = previous?.id ?: Uuid.random(),
            hostId = hostId,
            invitedPlayerId = invitedPlayerId,
            tableId = tableId,
            roomInstanceId = roomInstanceId,
            expiresAt = now + VALID_FOR,
        )
        invitations[invitation.id] = invitation
        issuedAt[hostId to invitedPlayerId] = now
        return invitation
    }

    /**
     * 房主是否剛邀請過這位玩家，還不能再次邀請。
     *
     * @param hostId 房主。
     * @param invitedPlayerId 要邀請的玩家。
     * @return 距離上一次邀請還不到 [REPEAT_INTERVAL] 時為 true。
     */
    fun wasInvitedRecently(hostId: Uuid, invitedPlayerId: Uuid): Boolean {
        discardExpired()
        return hostId to invitedPlayerId in issuedAt
    }

    /**
     * 找出玩家可以使用的邀請。
     *
     * @param id 邀請的識別碼。
     * @param playerId 要使用邀請的玩家。
     * @return 仍有效且發給這位玩家的邀請，否則為 null。
     */
    fun find(id: Uuid, playerId: Uuid): RoomInvitation? {
        discardExpired()
        return invitations[id]?.takeIf { it.invitedPlayerId == playerId }
    }

    /**
     * 邀請是否還在有效時間內。只讀取時鐘，可以在任何執行緒呼叫。
     *
     * @param invitation 先前找到的邀請。
     * @return 還沒過期時為 true。
     */
    fun isWithinTime(invitation: RoomInvitation): Boolean = clock.now() < invitation.expiresAt

    /**
     * 玩家成功加入後讓邀請失效。
     *
     * @param id 邀請的識別碼。
     */
    fun consume(id: Uuid) {
        invitations -= id
    }

    /** 移除過了有效時間的邀請，以及過了再次邀請間隔的紀錄。 */
    private fun discardExpired() {
        val now = clock.now()
        invitations.values.removeAll { now >= it.expiresAt }
        issuedAt.values.removeAll { now - it >= REPEAT_INTERVAL }
    }

    /** 邀請的時間限制。 */
    companion object {
        /** 邀請的有效時間。 */
        val VALID_FOR: Duration = 2.minutes

        /** 同一位房主再次邀請同一位玩家的最短間隔。 */
        val REPEAT_INTERVAL: Duration = 30.seconds
    }
}
