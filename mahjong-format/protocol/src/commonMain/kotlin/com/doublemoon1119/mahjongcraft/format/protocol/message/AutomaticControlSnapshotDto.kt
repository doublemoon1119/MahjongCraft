package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 只提供給對應玩家本人的本局自動操作權威快照。
 *
 * @property gameId 所屬對局識別碼。
 * @property matchId 所屬的場次。
 * @property ruleModuleId 所屬對局採用的規則模組 ID。
 * @property revision 建立快照時的權威 revision。
 * @property supportedControlIds 目前規則支援的完整控制 ID 集合。
 * @property enabledControlIds 該玩家目前已啟用的控制 ID 集合。
 * @property forcedControlIds 規則目前替該玩家強制打開的控制 ID 集合。
 */
@Serializable
@SerialName("automatic_control_snapshot")
data class AutomaticControlSnapshotDto(
    val gameId: String,
    val matchId: String,
    val ruleModuleId: String,
    val revision: Long,
    val supportedControlIds: Set<String>,
    val enabledControlIds: Set<String>,
    val forcedControlIds: Set<String>,
)
