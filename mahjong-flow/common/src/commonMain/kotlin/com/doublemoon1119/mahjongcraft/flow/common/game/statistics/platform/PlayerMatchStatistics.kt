package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 一位真人玩家在一場打完的對局中的戰績。
 *
 * @property playerId 玩家 UUID。
 * @property wonRoundCount 和牌的局數。同一局和牌多次算一局。
 * @property selfDrawnRoundCount 有自摸和牌的局數。
 * @property dealtInRoundCount 放銃的局數。一炮多響算一局。
 * @property finalRank 最終名次，從 1 開始。
 * @property finalScore 最終分數。
 */
@MahjongCraftPlatformApi
data class PlayerMatchStatistics(
    val playerId: Uuid,
    val wonRoundCount: Int,
    val selfDrawnRoundCount: Int,
    val dealtInRoundCount: Int,
    val finalRank: Int,
    val finalScore: Int,
) {
    init {
        require(wonRoundCount >= 0) { "Won rounds must not be negative" }
        require(selfDrawnRoundCount in 0..wonRoundCount) { "Self-drawn rounds must be between 0 and the won rounds" }
        require(dealtInRoundCount >= 0) { "Dealt-in rounds must not be negative" }
        require(finalRank >= 1) { "Final rank must be positive" }
    }
}
