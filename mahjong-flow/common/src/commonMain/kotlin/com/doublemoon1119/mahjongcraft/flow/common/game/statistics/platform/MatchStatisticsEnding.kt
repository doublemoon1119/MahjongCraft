package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/** 一場對局的結束方式。 */
@MahjongCraftPlatformApi
sealed interface MatchStatisticsEnding {
    /**
     * 正常打完，列入對局數據。
     *
     * @property roundCount 這場打了幾局，連莊與重來的局也各算一局。
     * @property finalRanksByPlayerId 以玩家 UUID 索引的最終名次，從 1 開始。
     * @property finalScoresByPlayerId 以玩家 UUID 索引的最終分數。
     * @property itemKinds 要累計的統計項目與累計方式，以項目 ID 索引。
     */
    @MahjongCraftPlatformApi
    data class Completed(
        val roundCount: Int,
        val finalRanksByPlayerId: Map<Uuid, Int>,
        val finalScoresByPlayerId: Map<Uuid, Int>,
        val itemKinds: Map<String, PlayerStatisticsItemKind> = emptyMap(),
    ) : MatchStatisticsEnding {
        init {
            require(roundCount > 0) { "A completed match must have a round" }
            require(finalRanksByPlayerId.keys == finalScoresByPlayerId.keys) { "Final ranks and scores must belong to the same players" }
        }
    }

    /** 沒有打完，不列入對局數據。 */
    @MahjongCraftPlatformApi
    data object Aborted : MatchStatisticsEnding
}
