package com.doublemoon1119.mahjongcraft.flow.server.game.decision

/**
 * 一個場地計時內容的比較鍵，見 [DecisionTimerSamples.keyOf]。
 *
 * @property clearGeneration 樣本的清除世代。
 * @property version 場地的版本。
 */
data class DecisionTimerKey(
    val clearGeneration: Long,
    val version: Long,
)
