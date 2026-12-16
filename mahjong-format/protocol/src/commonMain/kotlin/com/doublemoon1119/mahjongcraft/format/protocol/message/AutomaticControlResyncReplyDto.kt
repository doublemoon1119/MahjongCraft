package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 自動操作重新同步請求的回覆。
 *
 * @property requestId 回覆的請求，見 [AutomaticControlResyncRequestDto.requestId]。
 * @property snapshot 本人在請求那一場的目前快照。玩家已不在那一場、場次已換或對局已結束時為 `null`。
 */
@Serializable
@SerialName("automatic_control_resync_reply")
data class AutomaticControlResyncReplyDto(
    val requestId: String,
    val snapshot: AutomaticControlSnapshotDto?,
)
