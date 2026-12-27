package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** 結算期間把牌桌調暗的漸變。相鄰的結算面板之間維持調暗，不會先變亮又變暗。 */
class MouseModeBackdropFade {
    /** 目前調暗的程度，0 為沒有調暗，1 為完全調暗。 */
    var opacity: Double = 0.0
        private set

    /**
     * 前進一段時間。
     *
     * @param dimmed 是否要調暗。
     * @param elapsed 距離上一次過了多久。
     */
    fun advance(dimmed: Boolean, elapsed: Duration) {
        val change = elapsed / FADE_DURATION
        opacity = (opacity + if (dimmed) change else -change).coerceIn(0.0, 1.0)
    }

    /** 立刻恢復成沒有調暗。 */
    fun reset() {
        opacity = 0.0
    }

    private companion object {
        /** 從沒有調暗到完全調暗要多久。 */
        val FADE_DURATION: Duration = 500.milliseconds
    }
}
