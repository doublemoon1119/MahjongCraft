package com.doublemoon1119.mahjongcraft.flow.common.game.model

import kotlin.uuid.Uuid

/**
 * 終局結果中的一位玩家。
 *
 * @property playerId 玩家。
 * @property isAi 是否由 AI 操控。
 * @property finalScore 加計終局供託歸屬後的最終分數。
 * @property rank 最終名次，從 1 起算。
 */
data class MatchResultPlayer(
    val playerId: Uuid,
    val isAi: Boolean,
    val finalScore: Int,
    val rank: Int,
) {
    init {
        require(rank >= 1) { "Match result rank must be positive" }
    }
}
