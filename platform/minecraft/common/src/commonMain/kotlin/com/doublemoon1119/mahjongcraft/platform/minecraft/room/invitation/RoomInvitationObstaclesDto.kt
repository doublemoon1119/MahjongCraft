package com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation

import kotlinx.serialization.Serializable

/**
 * 房主目前不能邀請的線上玩家。沒有列出的線上玩家都可以邀請。
 *
 * @property tableId 房間所在的麻將桌 ID。
 * @property invitedPlayerId 這份回覆處理完的邀請對象。只是查詢時為 null。
 * @property obstacles 玩家 ID 對應不能邀請的原因。
 */
@Serializable
data class RoomInvitationObstaclesDto(
    val tableId: String,
    val invitedPlayerId: String?,
    val obstacles: Map<String, RoomInvitationObstacle>,
)
