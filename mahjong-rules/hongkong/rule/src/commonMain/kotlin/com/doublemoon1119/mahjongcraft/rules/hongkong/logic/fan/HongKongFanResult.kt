package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan

/**
 * 一個成立的番種與成立次數。
 *
 * @property type 成立的番種。
 * @property count 成立次數，例如兩副三元牌為 2。
 */
data class HongKongFanResult(
    val type: HongKongFanType,
    val count: Int,
) {
    init {
        require(count > 0) { "Fan count must be positive" }
    }

    /** 這個番種合計的番數。 */
    val totalFan: Int get() = type.fan * count
}
