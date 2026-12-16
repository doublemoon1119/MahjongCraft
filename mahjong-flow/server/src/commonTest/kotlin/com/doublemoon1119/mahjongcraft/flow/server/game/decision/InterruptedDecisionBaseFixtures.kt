package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.InterruptedDecisionBase
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * [playerId] 在 [game] 目前決策（不看計時資格）的保存。
 *
 * @param game 對局。
 * @param playerId 玩家，須正在做決策。
 * @param base 剩餘基本思考時間。
 * @return 保存。
 */
internal fun savedBase(game: Game, playerId: Uuid, base: Duration): InterruptedDecisionBase {
    val decision = checkNotNull(game.playerDecisionIdentity(playerId, PlayerActionContextResolver())) { "The player has no current decision" }
    return InterruptedDecisionBase(decision, base)
}

/**
 * 替 [playerId] 保存他在這一場目前決策的剩餘基本思考時間，取代其他保存。
 *
 * @param playerId 玩家，須正在做決策。
 * @param base 剩餘基本思考時間。
 * @return 保存之後的對局。
 */
internal fun Game.withInterruptedBase(playerId: Uuid, base: Duration): Game = copy(interruptedBaseByPlayerId = mapOf(playerId to savedBase(this, playerId, base)))
