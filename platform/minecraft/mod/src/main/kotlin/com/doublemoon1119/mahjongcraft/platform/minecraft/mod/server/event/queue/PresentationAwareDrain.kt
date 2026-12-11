package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.MainThreadDrain
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * 停機收尾使用的主執行緒抽取：每一輪處理一批全域主執行緒工作，再處理呈現佇列 session 自己的工作、項目與結算。
 *
 * - 呈現佇列這一輪有執行工作時，不等待就進入下一輪。
 * - 呈現佇列這一輪沒有工作時，由 [dispatcherDrain] 處理全域工作並等待，直到 [isDone] 成立、呈現佇列又有能進展的工作
 *   （見 [TablePresentationQueue.hasReadyStopWork]）或時限到。
 *   其他執行緒排入呈現佇列的工作不會喚醒這段等待，最晚在全域抽取的下一次定期檢查時發現。
 * - 只有 [isDone] 成立、而且這一輪呈現佇列沒有執行任何工作時才結束。全域工作這一輪是否有執行不影響結束。
 * - 第一輪之後，每一輪開始前都確認時限：時限已過就不再開始，只在 [isDone] 成立且呈現佇列沒有工作時回傳 true。
 *   等待逾時也直接回傳 false。
 * - 全域主執行緒工作的執行緒檢查與喚醒沿用 [dispatcherDrain]。
 *
 * @property dispatcherDrain 全域主執行緒派送器的抽取。
 * @property queue 存檔的呈現佇列。
 * @property timeSource 計算時限的時間來源。
 */
class PresentationAwareDrain(
    private val dispatcherDrain: MainThreadDrain,
    private val queue: TablePresentationQueue<*>,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : MainThreadDrain {
    override fun drainUntil(isDone: () -> Boolean, timeout: Duration): Boolean {
        val deadline = timeSource.markNow() + timeout
        var first = true
        while (true) {
            if (!first && !(-deadline.elapsedNow()).isPositive()) return isDone() && !queue.hasStopWork()
            first = false
            // 一批全域工作，不等待。
            dispatcherDrain.drainUntil(isDone = { true }, timeout = Duration.ZERO)
            val presented = queue.drainForStop()
            if (presented == 0 && isDone()) return true
            val remaining = -deadline.elapsedNow()
            if (!remaining.isPositive()) return false
            if (presented == 0 && !dispatcherDrain.drainUntil(isDone = { isDone() || queue.hasReadyStopWork() }, timeout = remaining)) return false
        }
    }
}
