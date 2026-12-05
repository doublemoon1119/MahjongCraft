package com.doublemoon1119.mahjongcraft.flow.network.dto.message

import kotlinx.serialization.Serializable

/**
 * 自動操作重新同步請求的回覆。
 *
 * @property requestId 回覆的請求，見 [AutomaticControlResyncRequestDto.requestId]。
 * @property snapshot 本人在請求那一場的目前快照。玩家已不在那一場、場次已換或對局已結束時為 `null`。
 */
@Serializable
data class AutomaticControlResyncReplyDto(
    val requestId: String,
    val snapshot: AutomaticControlSnapshotDto?,
)
