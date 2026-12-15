package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 自動操作更新等不到回覆時，客戶端要求伺服器重送本人目前的自動操作狀態。
 *
 * 玩家身分不屬於 payload。伺服器 adapter 必須從已驗證的連線取得。
 *
 * @property requestId 等待回覆的更新請求識別碼，回覆以它配對。
 * @property gameId 更新請求的對局識別碼。
 * @property matchId 更新請求所依據的場次。
 */
@Serializable
@SerialName("automatic_control_resync_request")
data class AutomaticControlResyncRequestDto(
    val requestId: String,
    val gameId: String,
    val matchId: String,
)
