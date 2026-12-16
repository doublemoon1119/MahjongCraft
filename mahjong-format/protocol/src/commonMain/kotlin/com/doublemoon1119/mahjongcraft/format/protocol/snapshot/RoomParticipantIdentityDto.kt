package com.doublemoon1119.mahjongcraft.format.protocol.snapshot

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 已授權公開的來源身分，不附位置或查詢能力。
 *
 * @property sourceId 完整來源識別碼。
 * @property subjectId 來源內的穩定主體 UUID。
 */
@Serializable
@SerialName("room_participant_identity")
data class RoomParticipantIdentityDto(
    val sourceId: String,
    val subjectId: String,
)
