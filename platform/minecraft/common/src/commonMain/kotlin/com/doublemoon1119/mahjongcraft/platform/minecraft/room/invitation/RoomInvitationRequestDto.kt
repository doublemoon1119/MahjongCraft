package com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation

import kotlinx.serialization.Serializable

/**
 * 房主在選擇玩家的畫面送出的要求。
 *
 * @property tableId 畫面顯示的麻將桌 ID。伺服器會核對它是不是送出者目前的房間。
 * @property invitedPlayerId 要邀請的玩家 ID。null 表示只查詢目前哪些玩家不能邀請。
 */
@Serializable
data class RoomInvitationRequestDto(
    val tableId: String,
    val invitedPlayerId: String?,
)
