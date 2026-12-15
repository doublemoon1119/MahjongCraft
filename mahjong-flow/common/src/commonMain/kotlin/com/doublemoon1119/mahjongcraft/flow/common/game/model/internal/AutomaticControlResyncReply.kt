package com.doublemoon1119.mahjongcraft.flow.common.game.model.internal

import kotlin.uuid.Uuid

/**
 * 自動操作重新同步請求的回覆。
 *
 * @property requestId 回覆的請求，見 [AutomaticControlResyncRequest.requestId]。
 * @property snapshot 本人在請求那一場的目前狀態。玩家已不在那一場、場次已換或對局已結束時為 null。
 */
data class AutomaticControlResyncReply(
    val requestId: Uuid,
    val snapshot: PlayerAutomaticControlSnapshot?,
)
