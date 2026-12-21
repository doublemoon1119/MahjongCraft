package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.logic.config.GameLength
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig
import com.doublemoon1119.mahjongcraft.logic.config.validate

/**
 * 最簡測試規則的設定：一萬到六萬各四張的牌山，起手一張，摸到與手牌相同的牌就能自摸。
 *
 * @property roundCount 整場的局數，範圍為 1～8。
 * @property paymentPerPlayer 自摸時每位其他玩家支付的點數，範圍為 1～100。
 * @property initialScore 每位玩家的起始分數，範圍為 1～10000。
 * @property forcesDrawnTileDiscard 規則是否替每位玩家強制打開自動摸切，用來測試規則強制的自動操作。
 */
data class MinimalTestRuleConfig(
    val roundCount: Int = 1,
    val paymentPerPlayer: Int = 10,
    val initialScore: Int = 100,
    val forcesDrawnTileDiscard: Boolean = false,
) : MahjongRuleConfig {
    override val scoreConfig: ScoreConfig = MinimalTestScoreConfig(initialScore)
    override val gameLength: GameLength = MinimalTestGameLength(roundCount)
    override val initialHandSize: Int = 1
    override val reservedTileCount: Int = 0
    override val minimumWinConstraint: Int = 0
    override val minPlayers: Int = 2
    override val maxPlayers: Int = 4
    override val multiRonPolicy: MultiRonPolicy = MultiRonPolicy(
        doubleRonResolution = RonResolution.NEAREST_WINNER,
        tripleRonResolution = RonResolution.NEAREST_WINNER,
    )
    override val revealsClosedKanTiles: Boolean = false

    init {
        require(roundCount in 1..8) { "roundCount must be between 1 and 8" }
        require(paymentPerPlayer in 1..100) { "paymentPerPlayer must be between 1 and 100" }
        require(initialScore in 1..10_000) { "initialScore must be between 1 and 10000" }
        validate()
    }
}
