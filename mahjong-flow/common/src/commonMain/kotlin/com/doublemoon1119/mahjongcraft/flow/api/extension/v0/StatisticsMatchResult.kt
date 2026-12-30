package com.doublemoon1119.mahjongcraft.flow.api.extension.v0

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig

/**
 * 玩家在一場打完的對局中的最終結果，用來計算 [PlayerStatisticsItem.MatchShare]。
 *
 * @property reasonId 整場結束原因識別碼。
 * @property ruleConfig 這場對局的規則設定。
 * @property finalRank 玩家的最終名次，從 1 開始。
 * @property finalScore 玩家的最終分數。
 */
class StatisticsMatchResult(
    val reasonId: String,
    val ruleConfig: MahjongRuleConfig,
    val finalRank: Int,
    val finalScore: Int,
)
