package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanResult
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape.GuobiaoWinningShape

/**
 * 國標麻將的計番結果。
 *
 * @property isWinningHand 是否可以和牌：牌型完整，且不含花牌的番數達到起和番數。
 * @property fanResults 選定拆法中成立的番種，依番種宣告順序排列。番數不足時仍列出。
 * @property shape 選定的拆法。牌型不完整或輸入不合理時為 null。
 */
data class GuobiaoHandValueResult(
    val isWinningHand: Boolean,
    val fanResults: List<GuobiaoFanResult>,
    val shape: GuobiaoWinningShape?,
) : HandValueResult {
    /** 包含花牌的總番數，用於付分。 */
    val totalFan: Int get() = fanResults.sumOf { it.totalFan }

    /** 不含花牌的番數，用於判斷是否達到起和番數。 */
    val qualifyingFan: Int get() = fanResults.filter { it.type != GuobiaoFanType.FlowerTile }.sumOf { it.totalFan }
}
