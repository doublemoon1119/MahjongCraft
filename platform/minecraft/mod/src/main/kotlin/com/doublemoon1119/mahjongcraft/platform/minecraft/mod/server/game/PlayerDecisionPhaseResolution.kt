package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.playerDecisionIdentity
import kotlin.uuid.Uuid

/**
 * 這場對局目前正在等 [playerId] 做哪一種決定。
 *
 * 規則選擇開著時只看規則選擇；沒有規則選擇且流程允許玩家操作時，才依桌況判斷是否輪到他打牌或回應別人的牌，見 [playerDecisionIdentity]。
 *
 * @param playerId 要查詢的玩家。
 * @param actionContexts 依桌況解析操作權的解析器。
 * @return 正在等待的決定種類。沒有在等這位玩家時為 null。
 */
internal fun Game.decisionPhaseFor(playerId: Uuid, actionContexts: PlayerActionContextResolver): PlayerDecisionPhase? = playerDecisionIdentity(playerId, actionContexts)?.phase
