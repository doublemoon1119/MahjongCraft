package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import kotlinx.coroutines.Job
import kotlinx.coroutines.future.await
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/**
 * 自動測試排入的開局。排入的伺服器工作在送出的同一步記下，中間沒有暫停點，所以呼叫端之後在任何時候被取消，[settle] 都等得到它。
 *
 * - 排入的工作交回開局的工作；沒有排入開局時交回 null。
 * - 只在同一個協程中使用。
 */
internal class AutotestMatchStarts {
    /** 已送出的排入工作，依送出順序。 */
    private val submissions = mutableListOf<CompletableFuture<Job?>>()

    /**
     * 在 [executor] 上排入開局並記下。
     *
     * @param executor 執行排入的執行緒，例如伺服器。
     * @param submit 排入開局，交回開局的工作；沒有排入時交回 null。
     * @return 排入工作結果的另一份。呼叫端取消它（例如等待它的協程被取消）不影響記下的那一份，[settle] 照樣等到排入工作結束。
     * @throws java.util.concurrent.RejectedExecutionException [executor] 不接受工作時丟出，這時沒有記下任何東西。
     */
    fun submit(executor: Executor, submit: () -> Job?): CompletableFuture<Job?> {
        val submission = CompletableFuture.supplyAsync(submit, executor)
        submissions += submission
        return submission.thenApply { it }
    }

    /** 等每一個排入工作結束，再等它排入的開局結束，不論提交或被拒絕。排入工作失敗時沒有開局要等。 */
    suspend fun settle() {
        submissions.forEach { submission -> submission.handle { job, _ -> job }.await()?.join() }
    }
}
