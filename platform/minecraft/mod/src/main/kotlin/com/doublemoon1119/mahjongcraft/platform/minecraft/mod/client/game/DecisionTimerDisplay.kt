package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
/**
 * 依最後收到的權威計時與本地時間產生 HUD 倒數。不自行宣告逾時。
 *
 * - 兩次同步之間依同步帶來的速率平滑倒數；速率為 0（例如世界暫停）時停在同步的剩餘時間，不算同步過期。
 * - 倒數前進超過 [STALE_AFTER] 仍沒有新同步時凍結並標記過期。以倒數前進的時間計，刻速較慢時容許較長的本地時間。
 *
 * @property timerStore 最後收到的權威計時。
 * @property clock 客戶端 runtime 的單調時間。
 */
class DecisionTimerDisplay(
    private val timerStore: ClientDecisionTimerStateStore,
    private val clock: MonotonicClock,
) {
    /** 目前應顯示的倒數。沒有有效計時時為 null。 */
    fun reading(): DecisionTimerReading? {
        val state = timerStore.state ?: return null
        val elapsed = state.countdownElapsed(clock.now() - state.receivedAt)
        val remaining = state.remainingAfter(elapsed.coerceAtMost(STALE_AFTER))
        return DecisionTimerReading(
            gameId = state.gameId,
            phase = state.phase,
            baseRemaining = remaining.base,
            reserveRemaining = remaining.reserve,
            isSynchronizationStale = elapsed > STALE_AFTER,
        )
    }

    internal companion object {
        /** 收不到新同步後允許繼續倒數的最長倒數時間。每秒同步下容許一次網路或 tick 抖動。 */
        val STALE_AFTER: Duration = 1_500.milliseconds
    }
}
