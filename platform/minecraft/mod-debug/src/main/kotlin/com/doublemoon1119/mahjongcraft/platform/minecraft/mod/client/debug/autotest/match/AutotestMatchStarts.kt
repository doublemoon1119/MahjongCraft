package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.autotestPollPause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.completionCause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.executeDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import java.util.concurrent.Executor

/**
 * 自動測試排入的開局。排入的伺服器工作在送出的同一步記下，中間沒有暫停點，所以呼叫端之後在任何時候被取消，[settle] 都等得到它。
 *
 * - 排入的工作交回開局的工作；沒有排入開局時交回 null。
 * - 只在同一個協程中使用。
 */
internal class AutotestMatchStarts {
    /** 已送出的排入工作，依送出順序。 */
    private val submissions = mutableListOf<Deferred<Job?>>()

    /**
     * 在 [executor] 上排入開局並記下。
     *
     * @param executor 執行排入的執行緒，例如伺服器。
     * @param submit 排入開局，交回開局的工作；沒有排入時交回 null。
     * @return 排入工作的結果，與記下的是同一份，只供讀取。等待它的協程被取消不影響它；直接取消它則 [settle] 不再等它排入的開局。
     * @throws java.util.concurrent.RejectedExecutionException [executor] 不接受工作時丟出，這時沒有記下任何東西。
     */
    fun submit(executor: Executor, submit: () -> Job?): Deferred<Job?> = executor.executeDeferred(submit).also { submissions += it }

    /**
     * 依送出順序等每一個排入工作結束，再等它排入的開局結束，不論提交或被拒絕。排入工作失敗時沒有開局要等。
     *
     * 執行排入的伺服器停止時不再等：伺服器收下了排入工作卻沒有執行時，這份工作與它的開局永遠不會結束。
     *
     * @param running 執行排入的伺服器是否還在執行。
     * @return 全部都結束時為 true；伺服器停止時還有沒結束的為 false。
     */
    suspend fun settle(running: () -> Boolean): Boolean {
        for (submission in submissions) {
            if (!awaitDone(running) { submission.isCompleted }) return false
            val start = if (submission.completionCause() == null) submission.await() else null
            if (start != null && !awaitDone(running) { start.isCompleted }) return false
        }
        return true
    }

    /**
     * 等 [done] 成立；[running] 不成立時不再等。
     *
     * @param running 執行的伺服器是否還在執行。
     * @param done 是否已結束。
     * @return [done] 成立時為 true。
     */
    private suspend fun awaitDone(running: () -> Boolean, done: () -> Boolean): Boolean {
        while (!done()) {
            if (!running()) return done()
            autotestPollPause()
        }
        return true
    }
}
