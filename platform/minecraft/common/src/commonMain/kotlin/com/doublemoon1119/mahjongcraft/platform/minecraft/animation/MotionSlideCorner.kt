package com.doublemoon1119.mahjongcraft.platform.minecraft.animation

/**
 * [MotionSlide] 途中的一個轉折點，以相對實體終點的偏移表示。
 *
 * @property offsetX 相對終點的 X 偏移。
 * @property offsetZ 相對終點的 Z 偏移。
 * @property yawOffsetDegrees 轉過這個角一半時的朝向，相對終點朝向的角差。
 */
data class MotionSlideCorner(val offsetX: Double, val offsetZ: Double, val yawOffsetDegrees: Float)
