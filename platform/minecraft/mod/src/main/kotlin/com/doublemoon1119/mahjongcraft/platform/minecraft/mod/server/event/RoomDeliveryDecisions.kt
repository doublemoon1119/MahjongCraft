package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import kotlin.uuid.Uuid

/** 依同一份已發布權威狀態決定房間通知要交付什麼。準備與最後送出前各判斷一次。 */
internal object RoomDeliveryDecisions {
    /** 離開者最後一次通知的內容。 */
    sealed interface DepartedView {
        /**
         * 交付他已不在房內的房間內容。
         *
         * @property room 用來裁切的目前房間。
         */
        data class InRoom(val room: Room) : DepartedView

        /** 場地已沒有房間也沒有對局，通知清除場地內容。 */
        data object Cleared : DepartedView

        /** 不交付。 */
        data object Skip : DepartedView
    }

    /**
     * 決定離開者的最後一次通知。
     *
     * - 房間仍是 [roomInstanceId] 這一次、名冊中沒有他且他已登記為觀察者：交付房間內容。
     * - 場地沒有房間也沒有對局，或房間仍是同一次但他沒有登記：通知清除。
     * - 其他情況，例如他已重新加入、房間已重建或已開局：不交付。
     *
     * @param state 已發布的權威狀態。
     * @param roomId 房間。
     * @param departedId 離開的玩家。
     * @param roomInstanceId 離開時的房間實例。
     * @param isRegistered 他是否已有這個房間的觀察者快照。
     * @return 要交付的內容。
     */
    fun departed(
        state: AuthoritativeStateSnapshot,
        roomId: Uuid,
        departedId: Uuid,
        roomInstanceId: Uuid,
        isRegistered: Boolean,
    ): DepartedView {
        val room = state.rooms[roomId]
        val departedFromSameRoom = room != null && room.admission.instanceId == roomInstanceId && departedId !in room.playerIds
        return when {
            departedFromSameRoom && isRegistered -> DepartedView.InRoom(room)
            departedFromSameRoom || (room == null && roomId !in state.games) -> DepartedView.Cleared
            else -> DepartedView.Skip
        }
    }

    /**
     * 決定房間已更新的通知是否仍可交付。
     *
     * @param state 已發布的權威狀態。
     * @param source 這次提交的房間。
     * @param targetPlayerId 收件者。
     * @return 已發布的房間仍是 [source] 且收件者仍是成員時為 true。
     */
    fun updated(state: AuthoritativeStateSnapshot, source: Room, targetPlayerId: Uuid): Boolean = state.rooms[source.id] === source && targetPlayerId in source.playerIds
}
