package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 一位玩家符合查詢條件的對局數據合計。只保存次數，比例由次數算出。
 *
 * @property roundCount 這些對局的局數合計。
 * @property wonRoundCount 和牌的局數。同一局和牌多次算一局。
 * @property selfDrawnRoundCount 有自摸和牌的局數。
 * @property dealtInRoundCount 放銃的局數。一炮多響算一局。
 * @property playerCount 這些對局中最多的玩家人數，也就是最後一名的名次。沒有對局時為 0。
 * @property matchCountByRank 以最終名次索引的對局數，名次從 1 開始。沒有拿過的名次不列出。
 * @property recentRanks 最近幾場的最終名次，最近結束的在前。
 * @property items 以項目 ID 索引的統計項目累計。沒有資料的項目不列出。
 * @property patternCounts 以和牌條目 ID 索引的達成次數。沒有達成過的條目不列出。
 * @property recentLargestWin 最近 [RECENT_RANK_LIMIT] 場中最大的和牌，大小相同時為較晚的一次。沒有和牌時為 null。
 */
@MahjongCraftPlatformApi
data class PlayerStatistics(
    val roundCount: Int,
    val wonRoundCount: Int,
    val selfDrawnRoundCount: Int,
    val dealtInRoundCount: Int,
    val playerCount: Int,
    val matchCountByRank: Map<Int, Int>,
    val recentRanks: List<Int>,
    val items: Map<String, PlayerStatisticsItemCount> = emptyMap(),
    val patternCounts: Map<String, Int> = emptyMap(),
    val recentLargestWin: StatisticsWonHand? = null,
) {
    init {
        require(roundCount >= 0) { "Round count must not be negative" }
        require(wonRoundCount in 0..roundCount) { "Won rounds must be between 0 and the round count" }
        require(selfDrawnRoundCount in 0..wonRoundCount) { "Self-drawn rounds must be between 0 and the won rounds" }
        require(dealtInRoundCount in 0..roundCount) { "Dealt-in rounds must be between 0 and the round count" }
        require(patternCounts.values.all { it >= 1 }) { "Pattern counts must be positive" }
        require(matchCountByRank.values.all { it >= 1 }) { "Match counts must be positive" }
        require(matchCountByRank.keys.all { it in 1..playerCount }) { "Ranks must be between 1 and the player count" }
        require(recentRanks.size <= matchCountByRank.values.sum()) { "Recent ranks must not exceed the match count" }
        require(recentRanks.all { it in matchCountByRank }) { "Recent ranks must be counted ranks" }
    }

    /** 對局數。 */
    val matchCount: Int get() = matchCountByRank.values.sum()

    /** 平均最終名次。沒有對局時為 null。 */
    val averageRank: Double?
        get() = matchCount.takeIf { it > 0 }?.let { matches ->
            matchCountByRank.entries.sumOf { (rank, count) -> rank.toLong() * count }.toDouble() / matches
        }

    /** 和牌局數占全部局數的比例。沒有打過任何一局時為 null。 */
    val winRate: Double? get() = shareOfRounds(wonRoundCount)

    /** 自摸局數占和牌局數的比例。沒有和過牌時為 null。 */
    val selfDrawRate: Double? get() = wonRoundCount.takeIf { it > 0 }?.let { selfDrawnRoundCount.toDouble() / it }

    /** 放銃局數占全部局數的比例。沒有打過任何一局時為 null。 */
    val dealInRate: Double? get() = shareOfRounds(dealtInRoundCount)

    /**
     * 最終名次為 [rank] 的對局占全部對局的比例。
     *
     * @param rank 名次，從 1 開始。
     * @return 從 0 到 1 的比例。沒有對局時為 null。
     */
    fun rankRate(rank: Int): Double? = matchCount.takeIf { it > 0 }?.let { matches -> (matchCountByRank[rank] ?: 0).toDouble() / matches }

    /**
     * 計算局數占全部局數的比例。
     *
     * @param rounds 局數。
     * @return 從 0 到 1 的比例。沒有打過任何一局時為 null。
     */
    private fun shareOfRounds(rounds: Int): Double? = roundCount.takeIf { it > 0 }?.let { rounds.toDouble() / it }

    /** 固定的對局數據。 */
    companion object {
        /** 列出的最近對局數上限。 */
        const val RECENT_RANK_LIMIT: Int = 10

        /** 沒有任何對局的對局數據。 */
        val EMPTY: PlayerStatistics = PlayerStatistics(
            roundCount = 0,
            wonRoundCount = 0,
            selfDrawnRoundCount = 0,
            dealtInRoundCount = 0,
            playerCount = 0,
            matchCountByRank = emptyMap(),
            recentRanks = emptyList(),
        )
    }
}
