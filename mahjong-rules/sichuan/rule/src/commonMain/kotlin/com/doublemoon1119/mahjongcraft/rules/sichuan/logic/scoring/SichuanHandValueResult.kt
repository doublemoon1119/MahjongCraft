package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult

/**
 * 四川麻將的計番結果。
 *
 * @property isWinningHand 是否成和：牌形完整、沒有缺門的牌，而且達到最低番數。
 * @property fans 成立的計番項目，牌型在前。不成和時為空。
 * @property rawFan 封頂前的番數。天胡、地胡為封頂番數。
 * @property totalFan 封頂後用來計分的番數。
 */
data class SichuanHandValueResult(
    val isWinningHand: Boolean,
    val fans: List<SichuanFanResult>,
    val rawFan: Int,
    val totalFan: Int,
) : HandValueResult {
    companion object {
        /** 不成和的結果。 */
        val NOT_WINNING: SichuanHandValueResult = SichuanHandValueResult(isWinningHand = false, fans = emptyList(), rawFan = 0, totalFan = 0)
    }
}
