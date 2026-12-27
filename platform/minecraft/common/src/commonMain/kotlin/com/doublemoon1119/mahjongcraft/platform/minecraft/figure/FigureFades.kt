package com.doublemoon1119.mahjongcraft.platform.minecraft.figure

import kotlin.time.Duration

/** 許多人物各自的淡入淡出。沒有記錄的人物完全不透明。 */
class FigureFades {
    /**
     * 一個人物的淡入淡出。
     *
     * @property opacity 上一次的不透明度。
     * @property at 上一次計算的時間。
     */
    private data class Fade(val opacity: Float, val at: Duration)

    /** 不是完全不透明的人物，以識別碼為鍵。 */
    private val fades = mutableMapOf<Int, Fade>()

    /**
     * 一個人物這一刻的不透明度。同一刻重複呼叫的結果相同。
     *
     * @param id 人物的識別碼。
     * @param target 目標不透明度。
     * @param now 目前的時間。
     * @return 0 到 1 之間的不透明度，0 表示不畫。
     */
    fun opacityOf(id: Int, target: Float, now: Duration): Float {
        val previous = fades[id] ?: Fade(opacity = OPAQUE, at = now)
        val opacity = FigureOpacity.approach(current = previous.opacity, target = target, elapsed = now - previous.at)
        if (opacity == OPAQUE && target == OPAQUE) fades.remove(id) else fades[id] = Fade(opacity, now)
        return opacity
    }

    /** 忘記所有人物，全部視為完全不透明。 */
    fun clear() {
        fades.clear()
    }

    private companion object {
        /** 完全不透明。 */
        const val OPAQUE = 1f
    }
}
