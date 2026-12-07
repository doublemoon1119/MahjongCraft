package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import kotlinx.serialization.Serializable

/**
 * 終局結果中的一位玩家。
 *
 * @property playerId 玩家 UUID 字串。
 * @property isAi 是否由 AI 操控。
 * @property finalScore 最終分數。
 * @property rank 最終名次，從 1 開始。
 */
@Serializable
data class MatchResultPlayerDto(
    val playerId: String,
    val isAi: Boolean,
    val finalScore: Int,
    val rank: Int,
)
