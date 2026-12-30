package com.doublemoon1119.mahjongcraft.platform.minecraft.achievement

/**
 * 統計門檻：玩家的統計值至少要達到 [atLeast]。
 *
 * @property statisticId 統計 ID，必須是 [AchievementStatisticIds] 的其中一個。
 * @property atLeast 最低值，至少為 1。
 */
data class StatisticThreshold(
    val statisticId: String,
    val atLeast: Int,
) {
    init {
        require(statisticId in AchievementStatisticIds.ALL) { "Unknown statistic $statisticId; expected one of ${AchievementStatisticIds.ALL.joinToString()}" }
        require(atLeast >= 1) { "Statistic threshold must be at least 1" }
    }
}
