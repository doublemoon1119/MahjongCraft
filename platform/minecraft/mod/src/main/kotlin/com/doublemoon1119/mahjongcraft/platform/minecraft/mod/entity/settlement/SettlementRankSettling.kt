package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

/**
 * 判斷分數排行榜上哪些列要播名次落定效果。
 *
 * 落定的列：
 * - 名次數字改變的玩家。
 * - 本局開始時跟別人同分、本局結束後不再跟任何人同分的玩家。例如第一局大家同分，起始名次只是座位順序，
 *   分數拉開後即使名次數字剛好沒變，也算排出了真正的名次。
 */
object SettlementRankSettling {
    /**
     * 找出要播名次落定效果的列。
     *
     * @param rows 排行榜的所有列。
     * @param previousScore 一列本局開始時的分數。
     * @param currentScore 一列本局結束後的分數。
     * @param previousRank 一列本局開始時的名次。
     * @param currentRank 一列本局結束後的名次。
     * @return 要播落定效果的列。
     */
    fun <T> settledRows(
        rows: List<T>,
        previousScore: (T) -> Int,
        currentScore: (T) -> Int,
        previousRank: (T) -> Int,
        currentRank: (T) -> Int,
    ): Set<T> {
        val previousCounts = rows.groupingBy(previousScore).eachCount()
        val currentCounts = rows.groupingBy(currentScore).eachCount()
        return rows.filterTo(mutableSetOf()) { row ->
            val separatedFromTie = previousCounts.getValue(previousScore(row)) > 1 && currentCounts.getValue(currentScore(row)) == 1
            previousRank(row) != currentRank(row) || separatedFromTie
        }
    }
}
