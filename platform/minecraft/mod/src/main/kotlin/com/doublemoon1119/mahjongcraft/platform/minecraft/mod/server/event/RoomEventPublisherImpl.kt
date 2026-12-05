package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.LeaveReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import kotlin.uuid.Uuid

/**
 * 房間事件不送任何封包。
 *
 * 客戶端的房間內容由觀察者視圖同步依權威狀態送達，房間事件本身沒有其他用途。
 */
class RoomEventPublisherImpl : RoomEventPublisher {
    override suspend fun publishJoin(roomId: Uuid, targetPlayerId: Uuid, joinedPlayerId: Uuid, reason: JoinReason) = Unit

    override suspend fun publishLeave(roomId: Uuid, targetPlayerId: Uuid, leftPlayerId: Uuid, reason: LeaveReason) = Unit

    override suspend fun publishReady(roomId: Uuid, targetPlayerId: Uuid, readyPlayerId: Uuid, isReady: Boolean) = Unit

    override suspend fun publishConfigChanged(roomId: Uuid, targetPlayerId: Uuid, newConfig: MahjongRuleConfig) = Unit

    override suspend fun publishUpdated(room: Room, targetPlayerId: Uuid) = Unit

    override suspend fun publishDeparted(roomId: Uuid, departedPlayerId: Uuid, roomInstanceId: Uuid, reason: LeaveReason) = Unit

    override suspend fun publishDissolved(roomId: Uuid, targetPlayerId: Uuid) = Unit
}
