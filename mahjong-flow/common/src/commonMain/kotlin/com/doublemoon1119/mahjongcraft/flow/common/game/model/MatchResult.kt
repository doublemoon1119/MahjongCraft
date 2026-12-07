package com.doublemoon1119.mahjongcraft.flow.common.game.model

import kotlin.uuid.Uuid

/**
 * 整場對局結束時固定的結果，終局提交時寫入，之後不再改變。
 *
 * @property matchId 結束的場次，同時是牌譜入口的編號。
 * @property players 依最終名次排列的玩家。
 */
data class MatchResult(
    val matchId: Uuid,
    val players: List<MatchResultPlayer>,
) {
    init {
        require(players.distinctBy { it.playerId }.size == players.size) { "Match result players must be unique" }
    }

    /** 看得到這份結果的玩家：不由 AI 操控的參與者。 */
    val audience: Set<Uuid> get() = players.filterNot { it.isAi }.mapTo(mutableSetOf()) { it.playerId }
}
