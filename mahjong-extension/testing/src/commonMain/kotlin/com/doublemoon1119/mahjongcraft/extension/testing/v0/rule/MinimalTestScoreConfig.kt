package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig

/**
 * 最簡測試規則的計分設定，沒有擊飛。
 *
 * @property initialScore 每位玩家的起始分數。
 */
internal data class MinimalTestScoreConfig(override val initialScore: Int) : ScoreConfig {
    override val bustThreshold: Int? = null
}
