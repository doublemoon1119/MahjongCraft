package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [MatchResult] 的 persistence DTO。
 *
 * @property matchId 結束的場次 UUID 字串。
 * @property players 依最終名次排列的玩家。
 */
@Serializable
@SerialName("match_result")
data class MatchResultPersistenceDto(
    val matchId: String,
    val players: List<MatchResultPlayerPersistenceDto>,
)
