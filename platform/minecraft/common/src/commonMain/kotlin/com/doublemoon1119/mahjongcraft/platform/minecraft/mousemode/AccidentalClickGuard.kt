package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * 忽略不是有意要打牌的點擊。
 *
 * 畫面剛出現、剛輪到自己、剛切回遊戲視窗時，玩家可能正好在點別的東西，這些時刻之後的一小段時間不接受點擊。
 *
 * @property quietTime 不接受點擊的時間。
 */
class AccidentalClickGuard(private val quietTime: Duration = DEFAULT_QUIET_TIME) {
    /** 什麼時候起接受點擊。 */
    private var acceptsFrom: Duration = Duration.ZERO

    /** 上一次看到的決策。 */
    private var decisionKey: String? = null

    /** 上一次更新時遊戲視窗是否在最前面。 */
    private var windowActive: Boolean = true

    /**
     * 從這一刻起暫時不接受點擊。
     *
     * @param now 目前的時間。
     */
    fun restart(now: Duration) {
        acceptsFrom = now + quietTime
    }

    /**
     * 更新目前的狀況。換了決策、視窗不在最前面，或剛切回視窗時，重新開始計算。
     *
     * @param decisionKey 目前決策的識別碼。沒有在等玩家決定時為 null。
     * @param windowActive 遊戲視窗是否在最前面。
     * @param now 目前的時間。
     */
    fun update(decisionKey: String?, windowActive: Boolean, now: Duration) {
        if (decisionKey != this.decisionKey || !windowActive || !this.windowActive) restart(now)
        this.decisionKey = decisionKey
        this.windowActive = windowActive
    }

    /**
     * 這一刻是否接受點擊。
     *
     * @param now 目前的時間。
     * @return 接受時為 true。
     */
    fun accepts(now: Duration): Boolean = now >= acceptsFrom

    private companion object {
        /** 預設不接受點擊的時間，短到有意的點擊不會被擋下。 */
        val DEFAULT_QUIET_TIME: Duration = 300.milliseconds
    }
}
