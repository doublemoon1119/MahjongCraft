package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * 判斷兩次點擊是否夠近，算是連點兩下。
 *
 * @property interval 兩次點擊最多間隔多久。
 */
class DoubleClickDetector(private val interval: Duration = DEFAULT_INTERVAL) {
    /** 上一次點擊的時間。沒有可以配對的點擊時為 null。 */
    private var previous: Duration? = null

    /**
     * 記錄一次點擊。
     *
     * @param now 目前的時間。
     * @return 和上一次點擊合成連點兩下時為 true，之後從頭計算。
     */
    fun click(now: Duration): Boolean {
        val paired = previous?.let { now - it <= interval } == true
        previous = if (paired) null else now
        return paired
    }

    /** 忘記上一次點擊，例如中間點了別的東西。 */
    fun reset() {
        previous = null
    }

    private companion object {
        /** 預設的最長間隔。 */
        val DEFAULT_INTERVAL: Duration = 400.milliseconds
    }
}
