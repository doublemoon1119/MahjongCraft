package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.GameLength

/**
 * 四川麻將一場打幾局。
 *
 * @property totalRounds 整場的局數。
 */
data class SichuanGameLength(override val totalRounds: Int = 1) : GameLength {
    init {
        require(totalRounds > 0) { "Total rounds must be positive" }
    }
}
