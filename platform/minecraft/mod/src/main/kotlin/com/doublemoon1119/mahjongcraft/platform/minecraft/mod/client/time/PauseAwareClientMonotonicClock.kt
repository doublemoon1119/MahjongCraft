package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time

import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

/**
 * 跟著客戶端 tick 前進的 [MonotonicClock]。
 *
 * - 第一個 tick 只記錄時間。之後每個 tick 都更新上一個 tick 的時間，只有這個 tick 未暫停時，才累加與上一個 tick 之間的間隔。
 *
 * - 單人遊戲暫停時內建伺服器也停止運作，這裡跟著停止，等待伺服器回覆的時間不會在暫停期間累積。
 * - 連到專用伺服器時遊戲不會暫停，照常前進。
 * - 客戶端 graph 以它作為 [MonotonicClock]。伺服器邏輯使用的時鐘跟著伺服器 tick 前進，屬於每次開啟的存檔，不提供給客戶端。
 */
class PauseAwareClientMonotonicClock : MonotonicClock {
    /** 未暫停期間累加的時間。 */
    private var elapsed = Duration.ZERO

    /** 上一個 tick 的系統單調時間。尚未經過任何 tick 時為 null。 */
    private var lastTick: Duration? = null

    /**
     * 註冊客戶端 tick 事件。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    @Suppress("DirectSystemTime")
    fun registerEvents(events: ClientEvents) {
        events.onClientTickEnd { client -> onTick(paused = client.isPaused, now = System.nanoTime().nanoseconds) }
    }

    /**
     * 記錄一個客戶端 tick。未暫停時累加與上一個 tick 之間的時間。
     *
     * @param paused 遊戲目前是否暫停。
     * @param now 這個 tick 的系統單調時間。
     */
    internal fun onTick(paused: Boolean, now: Duration) {
        val last = lastTick
        if (last != null && !paused) elapsed += now - last
        lastTick = now
    }

    override fun now(): Duration = elapsed
}
