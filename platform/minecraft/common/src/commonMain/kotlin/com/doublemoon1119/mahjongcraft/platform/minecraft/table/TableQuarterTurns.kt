package com.doublemoon1119.mahjongcraft.platform.minecraft.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide

/** 從局部南側轉到這一側要轉幾個直角，方向與 [rotateQuarterTurns] 相同。 */
internal val MahjongTableSide.quarterTurns: Int
    get() = when (this) {
        MahjongTableSide.SOUTH -> 0
        MahjongTableSide.WEST -> 1
        MahjongTableSide.NORTH -> 2
        MahjongTableSide.EAST -> 3
    }

/** 從朝北擺放的桌子轉到這個朝向要轉幾個直角，方向與 [rotateQuarterTurns] 相同。 */
internal val MahjongTableFacing.quarterTurns: Int
    get() = when (this) {
        MahjongTableFacing.NORTH -> 0
        MahjongTableFacing.EAST -> 1
        MahjongTableFacing.SOUTH -> 2
        MahjongTableFacing.WEST -> 3
    }

/** 桌子朝向相對於朝北擺放的轉角，以度為單位。 */
internal val MahjongTableFacing.quarterTurnYaw: Float get() = quarterTurns * QUARTER_TURN_DEGREES

/**
 * 繞桌子中心旋轉水平座標。由上往下看，每個直角把南側轉到西側，和 Minecraft 水平角度增加的方向相同。
 *
 * @param T 結果的型別。
 * @param x 旋轉前的 X 座標。
 * @param z 旋轉前的 Z 座標。
 * @param quarterTurns 轉幾個直角。負數為反向旋轉。
 * @param result 以旋轉後的 X 與 Z 座標建立結果。
 * @return [result] 建立的結果。
 */
internal inline fun <T> rotateQuarterTurns(x: Double, z: Double, quarterTurns: Int, result: (x: Double, z: Double) -> T): T = when (quarterTurns.mod(QUARTER_TURNS_PER_TURN)) {
    0 -> result(x, z)
    1 -> result(-z, x)
    2 -> result(-x, -z)
    else -> result(z, -x)
}

/** 一圈有幾個直角。 */
internal const val QUARTER_TURNS_PER_TURN: Int = 4

/** 一個直角的角度。 */
private const val QUARTER_TURN_DEGREES: Float = 90.0f
