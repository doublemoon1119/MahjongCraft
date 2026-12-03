package com.doublemoon1119.mahjongcraft.flow.common.room.service

import com.doublemoon1119.mahjongcraft.flow.common.room.model.RoomAdmissionState
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.LeaveReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import kotlin.uuid.Uuid

/**
 * 房間事件發布器。
 *
 * 負責處理房間內異步事件的廣播與通知，確保房間成員能接收到其他玩家狀態變更的消息。
 */
interface RoomEventPublisher {
    /**
     * 通知房間成員有玩家加入。
     *
     * @param roomId 房間 Uuid。
     * @param targetPlayerId 接收此通知的房間成員 Uuid。
     * @param joinedPlayerId 實際加入房間的玩家 Uuid。
     * @param reason 加入的原因。
     */
    suspend fun publishJoin(
        roomId: Uuid,
        targetPlayerId: Uuid,
        joinedPlayerId: Uuid,
        reason: JoinReason,
    )

    /**
     * 通知房間成員有玩家離開。
     *
     * @param roomId 房間 Uuid。
     * @param targetPlayerId 接收此通知的房間成員 Uuid。
     * @param leftPlayerId 實際離開房間的玩家 Uuid。
     * @param reason 離開的原因。
     */
    suspend fun publishLeave(
        roomId: Uuid,
        targetPlayerId: Uuid,
        leftPlayerId: Uuid,
        reason: LeaveReason,
    )

    /**
     * 通知房間成員有玩家切換準備狀態。
     *
     * @param roomId 房間 Uuid。
     * @param targetPlayerId 接收此通知的房間成員 Uuid。
     * @param readyPlayerId 切換準備狀態的玩家 Uuid。
     * @param isReady 該玩家目前的準備狀態。
     */
    suspend fun publishReady(
        roomId: Uuid,
        targetPlayerId: Uuid,
        readyPlayerId: Uuid,
        isReady: Boolean,
    )

    /**
     * 通知房間成員房間內容已更新，例如 AI 策略或排除名單改變。
     *
     * 只在已發布的房間仍是 [room] 這個實例、收件者仍是成員時交付，內容依收件者的身分從 [room] 裁切。房間已被後來的變更取代時不交付。
     *
     * @param room 這次提交的房間。
     * @param targetPlayerId 接收此通知的房間成員 Uuid。
     */
    suspend fun publishUpdated(room: Room, targetPlayerId: Uuid)

    /**
     * 通知剛離開或被移出房間的玩家，不寫入快照。
     *
     * - 房間仍是 [roomInstanceId] 這一次、玩家不在名冊中，且他已登記為這個房間的觀察者時，交付他已不在房內的房間內容。
     *   登記讓之後的解散能通知到他。
     * - 場地已沒有房間也沒有對局，或房間仍是同一次但他沒有登記時，通知清除場地內容。
     * - 其他情況不交付，例如他已重新加入、房間已重建或已開局。
     *
     * @param roomId 房間 Uuid。
     * @param departedPlayerId 離開房間的玩家 Uuid，同時是收件者。
     * @param roomInstanceId 離開時的房間實例，見 [RoomAdmissionState.instanceId]。
     * @param reason 離開的原因。
     */
    suspend fun publishDeparted(
        roomId: Uuid,
        departedPlayerId: Uuid,
        roomInstanceId: Uuid,
        reason: LeaveReason,
    )

    /**
     * 通知房間已解散，收件者清除這個場地的房間與對局內容。只在場地已沒有房間與對局時交付，不讀已移除的房間或收件者快照。
     *
     * @param roomId 已解散的房間 Uuid。
     * @param targetPlayerId 接收此通知的原成員或觀察者 Uuid。
     */
    suspend fun publishDissolved(roomId: Uuid, targetPlayerId: Uuid)

    /**
     * 通知房間成員房間配置已變更。
     *
     * @param roomId 房間 Uuid。
     * @param targetPlayerId 接收此通知的房間成員 Uuid。
     * @param newConfig 變更後的配置實例。
     */
    suspend fun publishConfigChanged(
        roomId: Uuid,
        targetPlayerId: Uuid,
        newConfig: MahjongRuleConfig,
    )
}
