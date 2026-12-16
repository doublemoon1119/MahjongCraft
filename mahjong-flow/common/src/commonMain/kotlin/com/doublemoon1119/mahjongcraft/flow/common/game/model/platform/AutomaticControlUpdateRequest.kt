package com.doublemoon1119.mahjongcraft.flow.common.game.model.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 玩家要求以一組控制項完整替換本人本局自動操作的請求。玩家身分不在請求內，由收到請求的連線決定。
 *
 * @property requestId 配對回覆的請求識別碼。
 * @property gameId 要更新的對局識別碼。
 * @property matchId 請求所依據的場次。
 * @property expectedRevision 請求所依據的自動操作版本，見 [PlayerAutomaticControlSnapshot.revision]。
 * @property enabledControlIds 要啟用的完整控制 ID 集合。
 */
@MahjongCraftPlatformApi
data class AutomaticControlUpdateRequest(
    val requestId: Uuid,
    val gameId: Uuid,
    val matchId: Uuid,
    val expectedRevision: Long,
    val enabledControlIds: Set<String>,
)
