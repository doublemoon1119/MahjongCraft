package com.doublemoon1119.mahjongcraft.flow.persistence.format.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import kotlinx.serialization.Serializable

/**
 * [MatchResultPlayer] 的 persistence DTO。
 *
 * @property playerId 玩家 UUID 字串。
 * @property isAi 是否由 AI 操控。
 * @property finalScore 最終分數。
 * @property rank 最終名次。
 */
@Serializable
data class MatchResultPlayerPersistenceDto(
    val playerId: String,
    val isAi: Boolean,
    val finalScore: Int,
    val rank: Int,
)
