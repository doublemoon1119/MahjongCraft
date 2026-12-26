package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

/**
 * 判斷是否要離開滑鼠模式時，玩家在某個 tick 的狀況。
 *
 * @property alive 是否活著。
 * @property dimensionId 所在的維度。
 * @property x 世界 X 座標。
 * @property y 世界 Y 座標。
 * @property z 世界 Z 座標。
 * @property hurtTicks 受傷後身體變紅還剩幾 tick。數字變大表示又受到傷害。
 * @property inReach 是否離牌桌夠近：自己的對局要摸得到手牌，旁觀時在附近就可以。
 */
data class MouseModePlayerCondition(
    val alive: Boolean,
    val dimensionId: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val hurtTicks: Int,
    val inReach: Boolean,
)
