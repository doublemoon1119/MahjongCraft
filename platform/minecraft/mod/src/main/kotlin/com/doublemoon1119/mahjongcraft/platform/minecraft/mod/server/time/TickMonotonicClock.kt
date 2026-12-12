package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time

import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import kotlinx.coroutines.DisposableHandle
import kotlin.time.Duration

/**
 * 對局使用的遊戲時間：以 tick 計數換算經過時間的 [MonotonicClock]，不是真實系統時間。
 *
 * - 每個世界模擬的 tick（[WorldSimulationTicks]）前進 50 毫秒。世界凍結（單步的步數除外）或單人遊戲暫停時不前進，
 *   暫停期間不算進玩家的思考時間。
 * - 只增不減，跨對局、跨桌共用同一個遞增計數，符合 [MonotonicClock] 只能在同一個 session 內比較的約定。
 * - [scheduleAfter] 以同一個計數排定遊戲時間的延遲工作。
 * - 伺服器維護工作的延遲不用這個時鐘，見 [ServerLoopTickScheduler]。
 */
class TickMonotonicClock : MonotonicClock {
    /** 計入的 tick 與到期工作。 */
    private val queue = TickTaskQueue()

    /**
     * 登記到世界模擬的 tick，每個世界模擬的 tick 結束時前進一個 tick。
     *
     * @param simulationTicks 世界模擬的 tick。
     */
    fun registerEvents(simulationTicks: WorldSimulationTicks) {
        simulationTicks.onSimulationTick { advanceTick() }
    }

    /** 前進一個 tick，並執行此時到期的 [scheduleAfter] 工作。 */
    internal fun advanceTick() {
        queue.advance()
    }

    override fun now(): Duration = TickTaskQueue.TICK_DURATION * queue.ticks.toDouble()

    /**
     * 排定 [block] 在 [delay] 的遊戲時間之後執行。
     *
     * @param delay 延遲時間。換算成 tick 時無條件進位，不足一個 tick 的正值等到下一個 tick。
     * @param block 到期時於 tick 回呼中執行的工作。
     * @return 取消 handle，移除還在佇列中的工作。
     */
    fun scheduleAfter(delay: Duration, block: Runnable): DisposableHandle = queue.scheduleAfter(delay, block)
}
