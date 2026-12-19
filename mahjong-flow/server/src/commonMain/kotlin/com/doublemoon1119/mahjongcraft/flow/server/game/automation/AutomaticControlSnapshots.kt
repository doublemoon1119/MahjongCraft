package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerAutomaticControlSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.forcedAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlin.uuid.Uuid

/**
 * 建立只包含 [playerId] 自身控制集合的權威快照。
 *
 * @param playerId 快照所屬玩家的識別碼。
 * @param moduleRegistry 取得對局規則與它支援的自動操作。
 * @return 僅包含指定玩家已啟用控制的權威快照。
 */
fun Game.automaticControlSnapshotFor(playerId: Uuid, moduleRegistry: MahjongModuleRegistry): PlayerAutomaticControlSnapshot {
    val module = moduleRegistry.getModule(tableState.config)
    return automaticControlSnapshotFor(playerId, module.id, module.getSupportedAutomaticControlIds(), forcedAutomaticControlIds(playerId, module))
}

/**
 * 建立只包含 [playerId] 自身控制集合的權威快照。
 *
 * @param playerId 快照所屬玩家的識別碼。
 * @param ruleModuleId 對局採用的規則模組 ID。
 * @param supportedControlIds 規則支援的自動操作 ID 集合。
 * @param forcedControlIds 規則目前替該玩家強制打開的控制 ID 集合。
 * @return 僅包含指定玩家已啟用控制的權威快照。
 */
fun Game.automaticControlSnapshotFor(
    playerId: Uuid,
    ruleModuleId: String,
    supportedControlIds: Set<String>,
    forcedControlIds: Set<String>,
): PlayerAutomaticControlSnapshot = PlayerAutomaticControlSnapshot(
    gameId = id,
    matchId = matchId,
    ruleModuleId = ruleModuleId,
    revision = automaticControlRevision,
    supportedControlIds = supportedControlIds,
    enabledControlIds = enabledAutomaticControlIdsByPlayerId[playerId].orEmpty(),
    forcedControlIds = forcedControlIds,
)
