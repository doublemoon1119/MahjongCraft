package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring

/**
 * 一手牌成立的一個計番項目。
 *
 * @property type 計番項目。
 * @property count 成立的次數，例如三組根為 3。其他項目為 1。
 */
data class SichuanFanResult(
    val type: SichuanFanType,
    val count: Int = 1,
) {
    init {
        require(count > 0) { "A fan entry must count at least once" }
    }
}
