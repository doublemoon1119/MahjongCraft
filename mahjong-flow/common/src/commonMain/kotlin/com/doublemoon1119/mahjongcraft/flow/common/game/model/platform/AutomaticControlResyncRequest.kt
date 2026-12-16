package com.doublemoon1119.mahjongcraft.flow.common.game.model.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 自動操作更新等不到回覆時，要求伺服器重送本人目前的自動操作狀態。玩家身分不在請求內，由收到請求的連線決定。
 *
 * @property requestId 等待回覆的更新請求，回覆以它配對。
 * @property gameId 更新請求的對局識別碼。
 * @property matchId 更新請求所依據的場次。
 */
@MahjongCraftPlatformApi
data class AutomaticControlResyncRequest(
    val requestId: Uuid,
    val gameId: Uuid,
    val matchId: Uuid,
)
