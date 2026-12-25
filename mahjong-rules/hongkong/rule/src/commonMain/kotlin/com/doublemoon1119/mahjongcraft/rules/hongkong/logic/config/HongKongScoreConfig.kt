package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig

/** 香港麻將固定的計分設定：每位玩家從零分開始，可以是負分，沒有擊飛。 */
data object HongKongScoreConfig : ScoreConfig {
    override val initialScore: Int = 0

    override val bustThreshold: Int? = null
}
