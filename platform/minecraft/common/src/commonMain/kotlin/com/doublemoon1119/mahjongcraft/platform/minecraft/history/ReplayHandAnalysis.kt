package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.logic.judgment.HandReadinessAnalysis

/**
 * 牌譜為一份桌況記下的各家聽的牌與會放銃的牌，與對局當時相同。
 *
 * @property readiness 各座位的手牌分析。沒有聽牌的座位不列出。
 * @property dealInTiles 手牌中打出會讓別家和牌的牌的局內牌索引。
 */
data class ReplayHandAnalysis(val readiness: Map<Int, HandReadinessAnalysis>, val dealInTiles: Set<Int>)
