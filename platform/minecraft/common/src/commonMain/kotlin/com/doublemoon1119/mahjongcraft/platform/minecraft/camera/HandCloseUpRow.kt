package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector

/**
 * 要移到鏡頭前面的一整排手牌。
 *
 * @property foot 手牌留在桌上時，整排立牌中間的牌底。
 * @property seatYaw 從座位面向桌子中心的 Minecraft 角度。
 * @property tiltDegrees 在鏡頭前面時往後傾斜多少。
 * @property width 整排的寬度，決定能放大多少。
 * @property standingReach 從中間到最右邊那張立牌右側的距離。
 * @property drawnReach 從中間到摸牌位置左側的距離。
 * @property rightReach 從中間到右端的距離，一律包含摸牌的位置。
 * @property tileSize 一張牌的大小。
 */
data class HandCloseUpRow(
    val foot: DiceAnimationVector,
    val seatYaw: Double,
    val tiltDegrees: Double,
    val width: Double,
    val standingReach: Double,
    val drawnReach: Double,
    val rightReach: Double,
    val tileSize: MahjongTileSize,
)
