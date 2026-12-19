package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import kotlin.uuid.Uuid

/**
 * 規則替玩家強制打開的本局自動操作。
 *
 * @param playerId 玩家識別碼。
 * @param module 對局採用的規則模組。
 * @return 強制打開的控制 ID。玩家不在對局時為空集合。
 * @throws IllegalStateException 規則強制打開不支援的控制時。
 */
internal fun Game.forcedAutomaticControlIds(playerId: Uuid, module: MahjongRuleModule<*>): Set<String> {
    val player = tableState.players.firstOrNull { it.id == playerId } ?: return emptySet()
    val forced = module.forcedAutomaticControlIds(tableState, player)
    check(module.getSupportedAutomaticControlIds().containsAll(forced)) { "A rule forced an automatic control it does not support: $forced" }
    return forced
}

/**
 * 玩家本局實際生效的自動操作：自己啟用的，加上規則強制打開的。
 *
 * @param playerId 玩家識別碼。
 * @param module 對局採用的規則模組。
 * @return 生效的控制 ID。
 */
internal fun Game.effectiveAutomaticControlIds(playerId: Uuid, module: MahjongRuleModule<*>): Set<String> = enabledAutomaticControlIdsByPlayerId[playerId].orEmpty().intersect(module.getSupportedAutomaticControlIds()) + forcedAutomaticControlIds(playerId, module)
