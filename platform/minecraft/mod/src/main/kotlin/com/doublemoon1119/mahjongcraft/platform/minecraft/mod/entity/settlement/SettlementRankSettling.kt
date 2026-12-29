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
     * @param T 排行榜一列的型別。
     * @param rows 排行榜的所有列。
     * @return 要播落定效果的列。
     */
    fun <T : SettlementRankingSnapshot> settledRows(rows: List<T>): Set<T> {
        val previousCounts = rows.groupingBy { it.previousScore }.eachCount()
        val currentCounts = rows.groupingBy { it.currentScore }.eachCount()
        return rows.filterTo(mutableSetOf()) { row ->
            val separatedFromTie = previousCounts.getValue(row.previousScore) > 1 && currentCounts.getValue(row.currentScore) == 1
            row.previousRank != row.currentRank || separatedFromTie
        }
    }
}
