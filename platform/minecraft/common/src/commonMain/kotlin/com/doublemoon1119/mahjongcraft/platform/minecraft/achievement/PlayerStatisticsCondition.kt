package com.doublemoon1119.mahjongcraft.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/**
 * 進度資料中「對局數據」條件的內容：指定規則的和牌條目或統計項目，合計至少要達到 [atLeast]。與 Minecraft 版本無關。
 *
 * @property ruleModuleIds 一起合計的規則模組 ID，至少一個。
 * @property patternIds 一起合計的和牌條目 ID，例如日麻的役種。同一次和牌有多個條目時分別計入。
 * @property itemIds 一起合計的統計項目 ID，取項目的合計值。
 * @property atLeast 最低值，至少為 1。
 */
data class PlayerStatisticsCondition(
    val ruleModuleIds: Set<String>,
    val patternIds: Set<String>,
    val itemIds: Set<String>,
    val atLeast: Int,
) {
    init {
        require(ruleModuleIds.isNotEmpty()) { "Player statistics condition must name at least one rule" }
        require(patternIds.isNotEmpty() || itemIds.isNotEmpty()) { "Player statistics condition must name a pattern or an item" }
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
        patternIds.sumOf { (rule.patternCounts[it] ?: 0).toLong() } + itemIds.sumOf { rule.items[it]?.total ?: 0L }
    } >= atLeast
}
