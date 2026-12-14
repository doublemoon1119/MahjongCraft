package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import kotlinx.coroutines.DisposableHandle
import kotlin.time.Duration

/**
 * 伺服器維護工作的延遲：每個伺服器 tick 結束時前進一個 tick，與對局的遊戲時間（[TickMonotonicClock]）分開。
 *
 * - 伺服器主執行緒派送器的協程 `delay` 與逾時用它，例如連線處理、送達重試與清理。
 * - 單人遊戲暫停時伺服器 tick 不前進，這裡也不前進。
 * - 延遲換算成 tick 時無條件進位，不足一個 tick 的正值等到下一個 tick。
 * - 同一個伺服器 tick 內，遊戲時鐘到期的工作先執行，再推進這裡的計數並執行到期的工作。所以遊戲時鐘的工作：
 *   - 排定不超過一個 tick 的延遲，同一刻就會執行；
 *   - 取消這一刻到期的工作，那個工作就不執行。
 * - 反過來，這裡的工作排定的遊戲時鐘工作，最快在下一個世界模擬的 tick 執行。
 */
class ServerLoopTickScheduler {
    /** 伺服器 tick 與到期工作。 */
    private val queue = TickTaskQueue()

    /**
     * 註冊 tick 事件，每個伺服器 tick 結束時前進一個 tick。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onServerTickEnd { advanceTick() }
    }

    /** 前進一個 tick，並執行此時到期的工作。 */
    internal fun advanceTick() {
        queue.advance()
    }

    /**
     * 排定 [block] 在 [delay] 之後執行。
     *
     * @param delay 延遲時間。
     * @param block 到期時於 tick 回呼中執行的工作。
     * @return 取消 handle，移除還在佇列中的工作。
     */
    fun scheduleAfter(delay: Duration, block: Runnable): DisposableHandle = queue.scheduleAfter(delay, block)
}
