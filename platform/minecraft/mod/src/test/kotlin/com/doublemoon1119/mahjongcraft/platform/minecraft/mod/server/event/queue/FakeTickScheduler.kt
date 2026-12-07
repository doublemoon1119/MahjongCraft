package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import kotlinx.coroutines.DisposableHandle
import kotlin.time.Duration

/** 測試用的 tick 時鐘，由測試推進。 */
internal class FakeTickScheduler : PresentationTickScheduler {
    /** 目前時間。 */
    private var now = Duration.ZERO

    /** 尚未到期的排程。 */
    private val scheduled = mutableListOf<Pair<Duration, Runnable>>()

    /** @return 尚未到期的排程數。 */
    val pending: Int get() = scheduled.size

    /** 為 true 時排程失敗。 */
    var failSchedules = false

    /** 不為 null 時，處置把手丟出這個失敗。 */
    var disposeFailure: Throwable? = null

    override fun scheduleAfter(delay: Duration, block: Runnable): DisposableHandle {
        check(!failSchedules) { "Scheduling failed" }
        val task = (now + delay) to block
        scheduled += task
        return DisposableHandle {
            scheduled.remove(task)
            disposeFailure?.let { throw it }
        }
    }

    /**
     * 推進時間並執行到期的排程。
     *
     * @param duration 推進量。
     */
    fun advance(duration: Duration) {
        now += duration
        val due = scheduled.filter { it.first <= now }
        scheduled -= due.toSet()
        due.forEach { it.second.run() }
    }
}
