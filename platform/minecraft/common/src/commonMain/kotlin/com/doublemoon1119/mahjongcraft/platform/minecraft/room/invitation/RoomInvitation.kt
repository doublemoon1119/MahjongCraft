package com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation

import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 房主對一位玩家發出的房間邀請。
 *
 * @property id 邀請的識別碼，聊天欄的加入按鈕以它指定邀請。
 * @property hostId 發出邀請的房主。
 * @property invitedPlayerId 被邀請的玩家，只有這位玩家能使用。
 * @property tableId 房間所在的麻將桌。
 * @property roomInstanceId 發出時的房間實例。房間解散後在同一張桌子重開的是另一個實例，不能使用這份邀請。
 * @property expiresAt 失效的時間，與 [RoomInvitations] 使用同一個時鐘。
 */
data class RoomInvitation(
    val id: Uuid,
    val hostId: Uuid,
    val invitedPlayerId: Uuid,
    val tableId: Uuid,
    val roomInstanceId: Uuid,
    val expiresAt: Duration,
)
