package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * 每張桌子各自依提交順序逐一執行權威清理，讓伺服器主執行緒的同步回呼不必等待清理完成。
 *
 * - 權威清理需要權威狀態與玩家歸屬的鎖。主執行緒的同步回呼以 runBlocking 等待這些鎖時，
 *   可能與排在前面、必須回到主執行緒才能繼續的協程互相等待。
 * - 同步回呼因此只登記清理，不阻塞等待已暫停的清理，由這裡以主執行緒協程執行。
 *   等待鎖時只暫停協程、不佔住主執行緒，桌子位置索引等只允許主執行緒修改的資料也在主執行緒變更。
 * - 同一張桌子的工作在前一項結束後才開始；佇列不讓不同桌子的工作互相等待，一張桌子的清理卡住時，其他桌子的清理照常開始。
 *   清理內容本身仍可能爭用共用的鎖或主執行緒。
 * - 一項工作被取消時，它在這張桌子的順序仍保留到它的前一項結束，後面的工作不會提早開始。
 * - 單一工作失敗只記錄錯誤，不影響後續工作。
 *
 * @property scope 目前 server session 的工作作用域。session 結束時尚未執行的工作隨之取消。
 * @property dispatchers 提供伺服器主執行緒排程器。
 */
class TableCleanupQueue(
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
) {
    /** 記錄單一清理工作的失敗。 */
    private val logger = mahjongCraftLogger(TableCleanupQueue::class)

    /** 每張桌子最後提交、還沒結束的清理工作的結束訊號。同一張桌子的下一項工作等它結束後才開始。 */
    private val lastJobByTable = mutableMapOf<Uuid, Job>()

    /**
     * 排入一項清理工作，不等待它完成。
     *
     * - 工作先在帳務中登記為這張桌子的最後一項，離開帳務之後才啟動。
     * - 在主執行緒呼叫且這張桌子前一項已完成時，工作會先執行到第一次暫停才返回。暫停後由主執行緒佇列繼續。
     *
     * @param tableId 清理的桌子。
     * @param description 失敗時寫入記錄的工作說明。
     * @param task 要在這張桌子前一項工作結束後執行的清理。
     * @return 代表這項清理的工作，可用來等待它結束。
     */
    fun submit(tableId: Uuid, description: String, task: suspend () -> Unit): Job {
        // 結束訊號在工作與它的前一項都結束後才完成；工作被取消時也保留這張桌子的順序。
        val finished = Job()
        val job = synchronized(lastJobByTable) {
            val previous = lastJobByTable[tableId]
            lastJobByTable[tableId] = finished
            scope.launch(dispatchers.main, start = CoroutineStart.LAZY) {
                try {
                    previous?.join()
                    task()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Exception) {
                    logger.error("Mahjong table cleanup failed: {}", description, failure)
                } finally {
                    withContext(NonCancellable) { previous?.join() }
                }
            }
        }
        job.invokeOnCompletion {
            finished.complete()
            synchronized(lastJobByTable) {
                if (lastJobByTable[tableId] === finished) lastJobByTable.remove(tableId)
            }
        }
        job.start()
        return job
    }

    /** 還有清理工作沒結束的桌子數，供測試確認帳務會移除已結束的工作。 */
    internal val pendingTableCount: Int get() = synchronized(lastJobByTable) { lastJobByTable.size }
}
