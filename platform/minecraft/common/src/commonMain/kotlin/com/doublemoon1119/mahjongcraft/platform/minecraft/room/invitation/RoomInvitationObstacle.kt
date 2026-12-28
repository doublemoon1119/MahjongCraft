package com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation

import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 房主目前不能邀請某位玩家的原因。
 *
 * @property translationKey 顯示給房主的原因。
 */
@Serializable
enum class RoomInvitationObstacle(val translationKey: String) {
    /** 已在這個房間裡。 */
    @SerialName("in_this_room")
    IN_THIS_ROOM(MinecraftRoomScreenKeys.INVITE_IN_THIS_ROOM),

    /** 在另一張麻將桌上。 */
    @SerialName("at_another_table")
    AT_ANOTHER_TABLE(MinecraftRoomScreenKeys.INVITE_AT_ANOTHER_TABLE),

    /** 關閉了接收邀請。 */
    @SerialName("declines_invitations")
    DECLINES_INVITATIONS(MinecraftRoomScreenKeys.INVITE_DECLINES),

    /** 剛邀請過。 */
    @SerialName("invited_recently")
    INVITED_RECENTLY(MinecraftRoomScreenKeys.INVITE_RECENTLY),
}
