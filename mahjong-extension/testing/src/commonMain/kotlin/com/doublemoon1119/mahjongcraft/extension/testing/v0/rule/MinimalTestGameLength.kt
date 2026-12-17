package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.logic.config.GameLength

/**
 * 最簡測試規則的固定局數。
 *
 * @property totalRounds 整場的局數。
 */
internal data class MinimalTestGameLength(override val totalRounds: Int) : GameLength {
    init {
        require(totalRounds > 0) { "totalRounds must be positive" }
    }
}
