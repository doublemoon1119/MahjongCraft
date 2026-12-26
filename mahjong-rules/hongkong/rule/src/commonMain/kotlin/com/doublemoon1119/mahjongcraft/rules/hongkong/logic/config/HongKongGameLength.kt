package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.GameLength

/**
 * 香港麻將一場打幾局，每四局換一次圈風。莊家續莊的局不計入。
 *
 * @property totalRounds 整場的局數。
 */
enum class HongKongGameLength(override val totalRounds: Int) : GameLength {
    /** 一局。 */
    OneGame(1),

    /** 一圈，四局。 */
    OneWind(4),

    /** 兩圈，八局。 */
    TwoWinds(8),

    /** 四圈，十六局。 */
    FourWinds(16),
}
