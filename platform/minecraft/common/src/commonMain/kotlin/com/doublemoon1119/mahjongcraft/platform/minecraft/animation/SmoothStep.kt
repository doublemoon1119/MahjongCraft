package com.doublemoon1119.mahjongcraft.platform.minecraft.animation

/**
 * 先慢後快再慢、兩端速度為 0 的平滑曲線。
 *
 * @param progress 進度。超出 0 到 1 時固定在兩端。
 * @return 平滑後的進度，0 到 1。
 */
fun smoothStep(progress: Double): Double {
    val clamped = progress.coerceIn(0.0, 1.0)
    return clamped * clamped * (3.0 - 2.0 * clamped)
}
