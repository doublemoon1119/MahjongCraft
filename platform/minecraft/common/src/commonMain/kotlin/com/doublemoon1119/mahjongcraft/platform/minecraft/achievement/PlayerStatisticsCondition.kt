package com.doublemoon1119.mahjongcraft.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/**
 * 進度資料中「對局數據」條件的內容：指定規則的各種次數合計至少要達到 [atLeast]。與 Minecraft 版本無關。
 *
 * [counts]、[ranks]、[patternIds] 與 [itemIds] 至少要有一種，同時指定時全部合計。
 *
 * @property ruleModuleIds 一起合計的規則模組 ID，至少一個。
 * @property counts 一起合計的共同次數，例如對局數。
 * @property ranks 一起合計的最終名次，從 1 開始。例如 1 與 2 為前兩名的次數。
 * @property patternIds 一起合計的和牌條目 ID，例如日麻的役種。同一次和牌有多個條目時分別計入。
 * @property itemIds 一起合計的統計項目 ID，取項目的合計值。
 * @property atLeast 最低值，至少為 1。
 */
data class PlayerStatisticsCondition(
    val ruleModuleIds: Set<String>,
    val counts: Set<PlayerStatisticsCount> = emptySet(),
    val ranks: Set<Int> = emptySet(),
    val patternIds: Set<String> = emptySet(),
    val itemIds: Set<String> = emptySet(),
    val atLeast: Int,
) {
    init {
        require(ruleModuleIds.isNotEmpty()) { "Player statistics condition must name at least one rule" }
        require(counts.isNotEmpty() || ranks.isNotEmpty() || patternIds.isNotEmpty() || itemIds.isNotEmpty()) { "Player statistics condition must name a count, rank, pattern or item" }
        require(ranks.all { it >= 1 }) { "Player statistics ranks start at 1" }
        (ruleModuleIds + patternIds + itemIds).forEach { id -> NamespacedId.requireValid(id) { "Player statistics condition ID must be namespaced: $id" } }
        require(atLeast >= 1) { "Player statistics threshold must be at least 1" }
    }

    /**
     * 玩家的累計是否達到門檻。
     *
     * @param totals 玩家在各規則的累計對局數據。
     * @return 是否達到。
     */
    fun matches(totals: List<PlayerStatisticsTotals>): Boolean = totals.filter { it.ruleModuleId in ruleModuleIds }.sumOf { rule ->
        counts.sumOf { it.read(rule).toLong() } + ranks.sumOf { (rule.matchCountByRank[it] ?: 0).toLong() } +
            patternIds.sumOf { (rule.patternCounts[it] ?: 0).toLong() } + itemIds.sumOf { rule.items[it]?.total ?: 0L }
    } >= atLeast
}
