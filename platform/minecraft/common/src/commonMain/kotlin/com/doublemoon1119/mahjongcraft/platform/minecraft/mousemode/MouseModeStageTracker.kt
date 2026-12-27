package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

/**
 * 決定鏡頭該看牌桌、演出還是結算面板。
 *
 * 一段演出結束到下一段出現之間可能隔幾個 tick，這段時間鏡頭留在原處，不會先回到牌桌又馬上離開。
 */
class MouseModeStageTracker {
    /** 鏡頭目前看著什麼。 */
    var stage: MouseModeStage = MouseModeStage.TABLE
        private set

    /** 最近一段演出結束後過了幾個 tick。 */
    private var idleTicks = 0

    /**
     * 前進一個 tick。
     *
     * @param showcase 胡大牌的演出是否正在播放。
     * @param settlement 結算面板是否正在顯示。
     * @return 鏡頭該看什麼。
     */
    fun update(showcase: Boolean, settlement: Boolean): MouseModeStage {
        val playing = when {
            showcase -> MouseModeStage.SHOWCASE
            settlement -> MouseModeStage.SETTLEMENT
            else -> null
        }
        idleTicks = if (playing == null) idleTicks + 1 else 0
        if (playing != null) {
            stage = playing
        } else if (idleTicks > HOLD_TICKS) {
            stage = MouseModeStage.TABLE
        }
        return stage
    }

    private companion object {
        /** 演出結束後鏡頭留在原處的 tick 數。 */
        const val HOLD_TICKS: Int = 10
    }
}
