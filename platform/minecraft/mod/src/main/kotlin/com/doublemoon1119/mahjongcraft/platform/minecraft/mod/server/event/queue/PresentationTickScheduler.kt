package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import kotlinx.coroutines.DisposableHandle
import kotlin.time.Duration

/** 以世界的 tick 時鐘排程延遲回呼。回呼在伺服器執行緒的 tick 結束時執行。 */
fun interface PresentationTickScheduler {
    /**
     * 在 [delay] 之後執行 [block]。
     *
     * @param delay 延遲，以遊戲 tick 換算。
     * @param block 到期時執行的回呼。
     * @return 取消排程的把手。
     */
    fun scheduleAfter(delay: Duration, block: Runnable): DisposableHandle
}
