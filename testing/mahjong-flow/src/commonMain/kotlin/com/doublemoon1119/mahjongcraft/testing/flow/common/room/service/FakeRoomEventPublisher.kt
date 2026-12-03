package com.doublemoon1119.mahjongcraft.testing.flow.common.room.service

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.LeaveReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import kotlin.uuid.Uuid

/**
 * 供測試使用的 [RoomEventPublisher] 模擬實作。
 *
 * - 依事件鍵紀錄最近一次發送的房間事件通知，讓單元測試驗證是否正確向特定玩家發送了關於特定目標的事件。
 * - 相同事件鍵再次收到通知時，取代先前的紀錄，不保留完整歷史。
 */
class FakeRoomEventPublisher : RoomEventPublisher {
    /**
     * 紀錄加入通知。
     *
     * Key: Triple(房間ID, 接收者ID, 事件主體ID)
     */
    private val joinNotifications = mutableMapOf<Triple<Uuid, Uuid, Uuid>, JoinReason>()

    /**
     * 紀錄離開通知。
     *
     * Key: Triple(房間ID, 接收者ID, 事件主體ID)
     */
    private val leaveNotifications = mutableMapOf<Triple<Uuid, Uuid, Uuid>, LeaveReason>()

    /**
     * 紀錄準備狀態通知。
     *
     * Key: Triple(房間ID, 接收者ID, 事件主體ID)
     */
    private val readyNotifications = mutableMapOf<Triple<Uuid, Uuid, Uuid>, Boolean>()

    /**
     * 紀錄房間配置變更通知。
     *
     * Key: Pair(房間ID, 接收者ID)
     */
    private val configChangeNotifications = mutableMapOf<Pair<Uuid, Uuid>, MahjongRuleConfig>()

    /** 依發送順序記錄的房間更新通知，元素為（房間ID, 接收者ID）。 */
    val updatedNotifications = mutableListOf<Pair<Uuid, Uuid>>()

    /** 依發送順序記錄的離開者最後房間內容。 */
    val departures = mutableListOf<Departure>()

    /** 依發送順序記錄的解散通知，元素為（房間ID, 接收者ID）。 */
    val dissolvedNotifications = mutableListOf<Pair<Uuid, Uuid>>()

    /**
     * 一次離開者最後房間內容的交付請求。
     *
     * @property roomId 房間 Uuid。
     * @property departedPlayerId 離開房間的玩家 Uuid。
     * @property roomInstanceId 離開時的房間實例。
     * @property reason 離開原因。
     */
    data class Departure(val roomId: Uuid, val departedPlayerId: Uuid, val roomInstanceId: Uuid, val reason: LeaveReason)

    override suspend fun publishJoin(
        roomId: Uuid,
        targetPlayerId: Uuid,
        joinedPlayerId: Uuid,
        reason: JoinReason,
    ) {
        joinNotifications[Triple(roomId, targetPlayerId, joinedPlayerId)] = reason
    }

    override suspend fun publishLeave(
        roomId: Uuid,
        targetPlayerId: Uuid,
        leftPlayerId: Uuid,
        reason: LeaveReason,
    ) {
        leaveNotifications[Triple(roomId, targetPlayerId, leftPlayerId)] = reason
    }

    override suspend fun publishReady(
        roomId: Uuid,
        targetPlayerId: Uuid,
        readyPlayerId: Uuid,
        isReady: Boolean,
    ) {
        readyNotifications[Triple(roomId, targetPlayerId, readyPlayerId)] = isReady
    }

    override suspend fun publishConfigChanged(
        roomId: Uuid,
        targetPlayerId: Uuid,
        newConfig: MahjongRuleConfig,
    ) {
        configChangeNotifications[roomId to targetPlayerId] = newConfig
    }

    override suspend fun publishUpdated(room: Room, targetPlayerId: Uuid) {
        updatedNotifications += room.id to targetPlayerId
    }

    override suspend fun publishDeparted(
        roomId: Uuid,
        departedPlayerId: Uuid,
        roomInstanceId: Uuid,
        reason: LeaveReason,
    ) {
        departures += Departure(roomId, departedPlayerId, roomInstanceId, reason)
    }

    override suspend fun publishDissolved(roomId: Uuid, targetPlayerId: Uuid) {
        dissolvedNotifications += roomId to targetPlayerId
    }

    /**
     * 獲取特定玩家收到的最近一次加入通知原因。
     *
     * @param roomId 房間 Uuid。
     * @param targetPlayerId 接收通知的成員 Uuid。
     * @param joinedPlayerId 發生事件的目標玩家 Uuid。
     * @return 該事件的 [JoinReason]，若無紀錄則回傳 null。
     */
    fun getJoinReason(
        roomId: Uuid,
        targetPlayerId: Uuid,
        joinedPlayerId: Uuid,
    ): JoinReason? = joinNotifications[Triple(roomId, targetPlayerId, joinedPlayerId)]

    /**
     * 獲取特定玩家收到的最近一次離開通知原因。
     *
     * @param roomId 房間 Uuid。
     * @param targetPlayerId 接收通知的成員 Uuid。
     * @param leftPlayerId 發生事件的目標玩家 Uuid。
     * @return 該事件的 [LeaveReason]，若無紀錄則回傳 null。
     */
    fun getLeaveReason(
        roomId: Uuid,
        targetPlayerId: Uuid,
        leftPlayerId: Uuid,
    ): LeaveReason? = leaveNotifications[Triple(roomId, targetPlayerId, leftPlayerId)]

    /**
     * 獲取特定玩家收到的最近一次準備狀態通知。
     *
     * @param roomId 房間 Uuid。
     * @param targetPlayerId 接收通知的成員 Uuid。
     * @param readyPlayerId 發生事件的目標玩家 Uuid。
     * @return 該觀察者收到的準備狀態，若無紀錄則回傳 null。
     */
    fun getReadyStatus(
        roomId: Uuid,
        targetPlayerId: Uuid,
        readyPlayerId: Uuid,
    ): Boolean? = readyNotifications[Triple(roomId, targetPlayerId, readyPlayerId)]

    /**
     * 獲取特定玩家收到的配置變更通知。
     *
     * @param roomId 房間 Uuid。
     * @param targetPlayerId 接收通知的成員 Uuid。
     * @return 該觀察者收到的最新配置，若無紀錄則回傳 null。
     */
    fun getConfigChangedNotification(
        roomId: Uuid,
        targetPlayerId: Uuid,
    ): MahjongRuleConfig? = configChangeNotifications[roomId to targetPlayerId]
}
