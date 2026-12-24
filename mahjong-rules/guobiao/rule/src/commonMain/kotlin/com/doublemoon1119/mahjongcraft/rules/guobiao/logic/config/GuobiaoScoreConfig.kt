package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig

/** 國標麻將固定的計分設定：每位玩家從零分開始，沒有擊飛。 */
data object GuobiaoScoreConfig : ScoreConfig {
    /** 和牌時每位對手都要付的底分。 */
    const val BASE_SCORE: Int = 8

    override val initialScore: Int = 0
    override val bustThreshold: Int? = null
}
