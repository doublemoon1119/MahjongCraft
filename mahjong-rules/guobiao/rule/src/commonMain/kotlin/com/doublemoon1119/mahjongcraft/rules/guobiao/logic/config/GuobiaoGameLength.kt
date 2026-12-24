package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.GameLength

/**
 * 國標麻將一場打幾局。莊家不連莊，每四局為一圈。
 *
 * @property totalRounds 整場的局數。
 */
enum class GuobiaoGameLength(override val totalRounds: Int) : GameLength {
    /** 一局。 */
    OneGame(1),

    /** 一圈，四局。 */
    OneWind(4),

    /** 兩圈，八局。 */
    TwoWinds(8),

    /** 四圈，十六局。 */
    FourWinds(16),
}
