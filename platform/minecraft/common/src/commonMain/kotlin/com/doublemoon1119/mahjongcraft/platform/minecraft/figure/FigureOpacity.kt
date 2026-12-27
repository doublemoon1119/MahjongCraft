package com.doublemoon1119.mahjongcraft.platform.minecraft.figure

import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** 擋住牌桌的人物淡入淡出時共用的不透明度。 */
object FigureOpacity {
    /** 半透明時的不透明度，與原版畫看得見的隱形生物相同。 */
    const val TRANSLUCENT: Float = 0.15f

    /** 從完全不透明到完全不畫所需的時間。 */
    val FADE: Duration = 200.milliseconds

    /**
     * 往目標不透明度前進一段時間，[FADE] 走完整個範圍。
     *
     * @param current 目前的不透明度。
     * @param target 目標不透明度。
     * @param elapsed 經過的時間。
     * @return 新的不透明度，不會越過目標。
     */
    fun approach(current: Float, target: Float, elapsed: Duration): Float {
        val step = (elapsed / FADE).toFloat()
        val difference = target - current
        return if (abs(difference) <= step) target else current + step * if (difference > 0f) 1f else -1f
    }
}
