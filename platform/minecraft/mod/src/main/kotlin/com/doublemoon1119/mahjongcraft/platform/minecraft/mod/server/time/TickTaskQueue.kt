package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time

import kotlinx.coroutines.DisposableHandle
import java.util.*
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * 以 tick 計數排定延遲工作的佇列。
 *
 * - 由擁有者決定哪些 tick 算數，每次呼叫 [advance] 前進一個 tick。
 * - 延遲換算成 tick 時無條件進位，不足一個 tick 的正值等到下一個 tick；零或負值在下一次 [advance] 執行。無限延遲永遠不執行。
 * - 到期 tick 相同的工作依排定順序執行。到期 tick 以排定當下的計數起算，所以較晚排定、延遲較短的工作可能與較早排定的工作在
 *   同一次 [advance] 執行，而且排在前面。
 * - 計數的讀取與排定都在同一把鎖內取同一個計數快照，可從任何執行緒排定；到期的工作在呼叫 [advance] 的執行緒上、鎖外執行。
 *   呼叫端負責讓 [advance] 依序呼叫、不重入。
 * - 取消只移除還在佇列中的工作；已在這一次 [advance] 取出的工作仍會執行。
 */
internal class TickTaskQueue {
    /** 已前進的 tick 數。 */
    private var elapsedTicks: Long = 0

    /** 排定工作的序號，讓同一個 tick 到期的工作依排定順序執行。 */
    private var nextSequence: Long = 0

    /** 等待到期的工作。 */
    private val pendingTasks = PriorityQueue<ScheduledTask>(compareBy<ScheduledTask> { it.dueAtTick }.thenBy { it.sequence })

    /** 保護計數、序號與佇列。 */
    private val lock = Any()

    /** 已前進的 tick 數。 */
    val ticks: Long
        get() = synchronized(lock) { elapsedTicks }

    /** 前進一個 tick，並在鎖外執行此時到期的工作。 */
    fun advance() {
        val dueTasks = mutableListOf<ScheduledTask>()
        synchronized(lock) {
            elapsedTicks++
            while (pendingTasks.isNotEmpty() && pendingTasks.peek().dueAtTick <= elapsedTicks) {
                dueTasks += pendingTasks.poll()
            }
        }
        dueTasks.forEach { it.block.run() }
    }

    /**
     * 排定 [block] 在 [delay] 之後的到期 tick 執行。
     *
     * @param delay 延遲時間。
     * @param block 到期時執行的工作。
     * @return 取消 handle，移除還在佇列中的工作。
     */
    fun scheduleAfter(delay: Duration, block: Runnable): DisposableHandle {
        if (delay.isInfinite() && delay.isPositive()) return DisposableHandle {}
        val delayTicks = ceil(delay.coerceAtLeast(Duration.ZERO) / TICK_DURATION).toLong()
        val task = synchronized(lock) {
            ScheduledTask(dueAtTick = elapsedTicks + delayTicks, sequence = nextSequence++, block = block).also(pendingTasks::add)
        }
        return DisposableHandle { synchronized(lock) { pendingTasks.remove(task) } }
    }

    /**
     * 等待到指定 tick 執行的工作。
     *
     * @property dueAtTick 工作可執行的絕對 tick。
     * @property sequence 排定的順序。
     * @property block 到期時要執行的回呼。
     */
    private class ScheduledTask(
        val dueAtTick: Long,
        val sequence: Long,
        val block: Runnable,
    )

    companion object {
        /** Minecraft 正常運行時一個 tick 對應的時間（20 TPS）。 */
        val TICK_DURATION: Duration = 50.milliseconds
    }
}
