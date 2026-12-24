package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape

import com.doublemoon1119.mahjongcraft.logic.judgment.StandardHandGroup

/**
 * 和牌中的一副順子、刻子或槓，已宣告與手中的牌都以此表示。
 *
 * @property group 牌面內容。槓以刻子表示。
 * @property isKong 是否為槓。
 * @property isConcealed 是否為暗的。吃、碰、明槓，以及由別人打出的牌完成的組合都不算暗。
 */
data class GuobiaoHandGroup(
    val group: StandardHandGroup,
    val isKong: Boolean,
    val isConcealed: Boolean,
)
