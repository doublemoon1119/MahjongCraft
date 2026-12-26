package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.shape

import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandGroup

/**
 * 食糊牌型中的一副順子、刻子或槓。
 *
 * @property group 牌面內容。槓以刻子表示。
 * @property isKong 是否為槓。
 */
data class HongKongHandGroup(
    val group: StandardHandGroup,
    val isKong: Boolean,
)
