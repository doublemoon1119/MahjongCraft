package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.withLock
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * 一個呈現佇列 session 的主執行緒派送器，使用 session 擷取的伺服器。
 *
 * - 截止之後（見 [PresentationQueueSession.isCutOff]）所有進入點都視為已退休：[isDispatchNeeded] 為 true，
 *   [dispatch] 丟棄工作，延遲不再排程，已排入的工作執行前再確認一次。
 * - 不在擷取的伺服器執行緒時排入 session 自己的工作佇列，再請伺服器處理；tick 結束的備援抽取也處理這個佇列。
 * - 延遲以世界的 tick 時鐘排程，到期後經同一個派送器執行。每次排程先建立計時記錄，到期、取消與退休各自以記錄的狀態判斷。
 *   tick 時鐘排程失敗時記錄改為已處置，失敗交給等待的協程。
 * - 執行工作時丟出的任何例外都交給 [onTaskFailure]，這一批剩下的工作留在佇列中。
 *
 * @param W 擷取的伺服器執行緒型別。
 * @property session 所屬的 session。
 * @property tickScheduler 世界的 tick 時鐘。
 * @property onTaskFailure 工作丟出例外時呼叫，走佇列的致命錯誤路徑。
 */
@OptIn(InternalCoroutinesApi::class, ExperimentalCoroutinesApi::class)
internal class SessionMainDispatcher<W : PresentationServerThread>(
    private val session: PresentationQueueSession<W>,
    private val tickScheduler: PresentationTickScheduler,
    private val onTaskFailure: (Throwable) -> Unit,
) : CoroutineDispatcher(),
    Delay {
    /** 記錄被丟棄的工作。 */
    private val logger = mahjongCraftLogger(SessionMainDispatcher::class)

    /** 截止之後被丟棄的工作數。 */
    private val dropped = AtomicLong()

    /** @return 截止之後被丟棄的工作數。 */
    val droppedCount: Long get() = dropped.get()

    override fun isDispatchNeeded(context: CoroutineContext): Boolean = session.isCutOff() || !session.world.isCurrentThread

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        val accepted = session.lock.withLock {
            if (session.isCutOff()) {
                false
            } else {
                session.taskQueue.addLast(block)
                true
            }
        }
        if (!accepted) {
            dropped.incrementAndGet()
            logger.debug("Dropped presentation work after the queue was retired")
            return
        }
        try {
            session.world.execute { drainTasks() }
        } catch (failure: Exception) {
            // tick 結束的備援抽取會接續處理 session 的工作佇列。
            logger.warn("Could not ask the server to run presentation work; the tick-end drain will run it", failure)
        } catch (failure: Error) {
            onTaskFailure(failure)
        }
    }

    /**
     * 在伺服器執行緒執行目前排入的工作，最多執行呼叫當下的數量。每個工作取出前確認尚未截止。
     *
     * 工作丟出例外時交給 [onTaskFailure] 並停止這一批。
     *
     * @return 執行的工作數。
     */
    fun drainTasks(): Int {
        val count = session.lock.withLock { session.taskQueue.size }
        var executed = 0
        repeat(count) {
            val task = session.lock.withLock { if (session.isCutOff()) null else session.taskQueue.removeFirstOrNull() } ?: return executed
            executed++
            try {
                task.run()
            } catch (failure: Throwable) {
                onTaskFailure(failure)
                return executed
            }
        }
        return executed
    }

    override fun scheduleResumeAfterDelay(timeMillis: Long, continuation: CancellableContinuation<Unit>) {
        val record = schedule(timeMillis) {
            dispatch(continuation.context) { with(continuation) { resumeUndispatched(Unit) } }
        } ?: return
        continuation.invokeOnCancellation { cancel(record) }
    }

    override fun invokeOnTimeout(timeMillis: Long, block: Runnable, context: CoroutineContext): DisposableHandle {
        val record = schedule(timeMillis) { dispatch(context, block) } ?: return DisposableHandle {}
        return DisposableHandle { cancel(record) }
    }

    /**
     * 建立計時記錄並以 tick 時鐘排程。截止之後不排程。
     *
     * @param timeMillis 延遲毫秒數。
     * @param fire 到期且記錄仍待執行時呼叫。
     * @return 計時記錄。已截止時為 null。
     */
    private fun schedule(timeMillis: Long, fire: () -> Unit): TimerRecord? {
        val record = session.lock.withLock {
            if (session.isCutOff()) return null
            TimerRecord().also { session.timers += it }
        }
        val handle = try {
            scheduleRecord(timeMillis, record, fire)
        } catch (failure: Throwable) {
            session.lock.withLock {
                record.state = TimerState.Disposed
                session.timers -= record
            }
            throw failure
        }
        val disposeNow = session.lock.withLock {
            when (record.state) {
                TimerState.Pending -> {
                    record.handle = handle
                    false
                }
                TimerState.Disposed -> true
                TimerState.Fired -> false
            }
        }
        if (disposeNow) handle.dispose()
        return record
    }

    /**
     * 以 tick 時鐘排程一個計時記錄。到期時只在記錄仍待執行時呼叫 [fire]。
     *
     * @param timeMillis 延遲毫秒數。
     * @param record 計時記錄。
     * @param fire 到期時呼叫。
     * @return 排程的把手。
     */
    private fun scheduleRecord(timeMillis: Long, record: TimerRecord, fire: () -> Unit): DisposableHandle = tickScheduler.scheduleAfter(timeMillis.milliseconds) {
        val due = session.lock.withLock {
            if (record.state != TimerState.Pending) {
                false
            } else {
                record.state = TimerState.Fired
                record.handle = null
                session.timers -= record
                true
            }
        }
        if (due) fire()
    }

    /**
     * 取消一個尚未到期的計時記錄並處置它的把手。
     *
     * @param record 計時記錄。
     */
    private fun cancel(record: TimerRecord) {
        val handle = session.lock.withLock {
            if (record.state != TimerState.Pending) return
            record.state = TimerState.Disposed
            session.timers -= record
            record.handle.also { record.handle = null }
        }
        handle?.dispose()
    }
}
