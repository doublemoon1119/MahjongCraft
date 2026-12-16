package com.doublemoon1119.mahjongcraft.rules.riichi.logic.component

/** 一支立直棒代表的點數，宣告時支付、收取供託時使用相同單位。 */
const val RIICHI_STICK_POINTS: Int = 1000

/**
 * 場上供託的上限：9,999 支立直棒的點數，遠大於實際對局能累積的量。
 *
 * 存檔被改成超出這個值時，桌況在載入時就被拒絕，不會在之後的結算中被當成有效的供託付給玩家。
 */
const val RIICHI_MAX_POT_POINTS: Int = 9_999 * RIICHI_STICK_POINTS
