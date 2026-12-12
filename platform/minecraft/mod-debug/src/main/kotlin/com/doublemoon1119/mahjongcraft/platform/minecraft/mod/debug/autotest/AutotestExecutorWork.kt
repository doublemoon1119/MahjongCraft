package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.completeWith
import java.util.concurrent.Executor

/**
 * 在這個執行緒（例如伺服器）上執行 [work]，以 [Deferred] 交回結果。
 *
 * - [work] 回傳時以它的值完成；丟出例外時以那個例外結束。
 * - 執行緒允許時（例如已在伺服器執行緒上）[work] 可能立即執行，回傳時結果已完成。
 * - 等待結果的一方被取消不影響 [work]，也不影響交回的結果。
 * - 執行緒收下了 [work] 卻沒有執行（例如伺服器已停止）時，交回的結果永遠不會完成；等待的一方要以自己的結束條件收尾。
 *
 * @param T 結果。
 * @param work 要執行的工作。
 * @return [work] 的結果。
 * @throws java.util.concurrent.RejectedExecutionException 執行緒不接受工作時丟出，這時 [work] 不會執行。
 */
internal fun <T> Executor.executeDeferred(work: () -> T): Deferred<T> {
    val result = CompletableDeferred<T>()
    execute { result.completeWith(runCatching(work)) }
    return result
}
