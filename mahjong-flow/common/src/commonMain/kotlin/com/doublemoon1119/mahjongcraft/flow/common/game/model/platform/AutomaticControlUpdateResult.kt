package com.doublemoon1119.mahjongcraft.flow.common.game.model.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 伺服器對一筆自動操作更新請求的回覆。
 *
 * @property requestId 回覆的請求，見 [AutomaticControlUpdateRequest.requestId]。
 * @property gameId 請求的對局識別碼。
 * @property result 處理結果。
 * @property snapshot 處理後本人的自動操作狀態。無法提供時為 null。
 */
@MahjongCraftPlatformApi
data class AutomaticControlUpdateResult(
    val requestId: Uuid,
    val gameId: Uuid,
    val result: AutomaticControlUpdateResultKind,
    val snapshot: PlayerAutomaticControlSnapshot?,
)
