package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig

/**
 * 香港麻將的計分設定。每位玩家從零分開始，可以是負分，沒有擊飛。
 *
 * @property discardPayment 食出銃時由誰付分。
 * @property pointScale 番數增加時分數的倍率。
 */
data class HongKongScoreConfig(
    val discardPayment: HongKongDiscardPayment = HongKongDiscardPayment.DiscarderOnly,
    val pointScale: HongKongPointScale = HongKongPointScale.HalfSpicy,
) : ScoreConfig {
    override val initialScore: Int get() = 0

    override val bustThreshold: Int? get() = null
}
