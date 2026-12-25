package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanResult
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.shape.HongKongWinningShape

/**
 * 香港麻將的計番結果。
 *
 * @property isWinningHand 是否可以食糊：牌型完整或花牌足夠，且達到起糊番數。
 * @property fanResults 選定拆法中成立的番種，依番種宣告順序排列。番數不足時仍列出。
 * @property shape 選定的拆法。以花牌食糊、牌型不完整或輸入不合理時為 null。
 */
data class HongKongHandValueResult(
    val isWinningHand: Boolean,
    val fanResults: List<HongKongFanResult>,
    val shape: HongKongWinningShape?,
) : HandValueResult {
    /** 成立番種的番數總和，不套用上限。 */
    val uncappedFan: Int get() = fanResults.sumOf { it.totalFan }

    /** 套用上限後的番數，用於起糊判斷與付分。 */
    val totalFan: Int get() = minOf(uncappedFan, HongKongFanType.MAX_FAN)
}
