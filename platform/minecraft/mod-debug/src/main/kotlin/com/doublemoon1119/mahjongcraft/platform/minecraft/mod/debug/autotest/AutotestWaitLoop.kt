package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import kotlin.time.Duration.Companion.milliseconds

/**
 * 沒有時限的等待：反覆檢查到等到或不可能等到為止。
 *
 * - 每次檢查前先確認沒有被取消，再問 [lifetime] 等待還能不能結束，例如用戶端已離開開始等待時的世界；有原因時以失敗結束，不再檢查。
 *   檢查回報等到時再問一次，檢查期間等待已不可能結束時仍以失敗結束。
 * - [poll] 回報等到時回傳它的值，回報不可能等到時以它的原因失敗；還沒等到時把看到的情況與當時的遊戲時間記進等待紀錄，
 *   [pause] 之後再檢查。檢查的次數與間隔不決定結果。
 * - 不論怎麼結束（包括被取消，取消照常往外傳），都從等待紀錄移除。
 *
 * @param registration 這項等待在等待紀錄中的登記，結束時關閉。
 * @param lifetime 等待已不可能結束的原因。還可以結束時為 null。
 * @param gameTime 目前的世界遊戲時間。不在世界中時為 null。
 * @param pause 兩次檢查之間的暫停。
 * @param poll 每次檢查。只讀已保留或只會往前的資料，不等待產生資料的一方；可以為了取得已保留的資料而暫停，例如讀權威狀態。
 * @return 等到的值或失敗原因。
 */
internal suspend fun <T> awaitWaitOutcome(
    registration: AutotestPendingWaits.Registration,
    lifetime: () -> String?,
    gameTime: () -> Long?,
    pause: suspend () -> Unit,
    poll: suspend () -> AutotestWaitOutcome<T>,
): AutotestWaitResult<T> {
    try {
        while (true) {
            currentCoroutineContext().ensureActive()
            lifetime()?.let { reason -> return AutotestWaitResult.Failed(reason) }
            when (val outcome = poll()) {
                is AutotestWaitOutcome.Ready -> return lifetime()?.let { AutotestWaitResult.Failed(it) } ?: AutotestWaitResult.Ready(outcome.value)
                is AutotestWaitOutcome.Failed -> return AutotestWaitResult.Failed(outcome.reason)
                is AutotestWaitOutcome.Pending -> registration.observe(outcome.observation, gameTime())
            }
            pause()
        }
    } finally {
        registration.close()
    }
}

/**
 * 等待依附的對象：開始等待時記下，每次檢查前與目前的比對，見 [waitLifetimeEnd]。以參考比較，不看內容。
 *
 * @property world 世界。
 * @property connection 與伺服器的連線。
 * @property server 執行遊戲的伺服器。
 */
internal class AutotestWaitAnchors(val world: Any?, val connection: Any?, val server: Any?)

/**
 * 等待已不可能結束的原因：開始等待時的世界、連線或伺服器已換掉，或伺服器已停止。
 *
 * @param operation 在等什麼。
 * @param captured 開始等待時的對象。
 * @param current 目前的對象。
 * @param serverRunning 開始等待時的伺服器是否仍在執行。沒有伺服器時不看。
 * @return 原因。還可以結束時為 null。
 */
internal fun waitLifetimeEnd(operation: String, captured: AutotestWaitAnchors, current: AutotestWaitAnchors, serverRunning: Boolean): String? = when {
    current.world !== captured.world -> "The world changed while waiting for $operation"
    current.connection !== captured.connection -> "The connection changed while waiting for $operation"
    current.server !== captured.server -> "The server changed while waiting for $operation"
    captured.server != null && !serverRunning -> "The server stopped while waiting for $operation"
    else -> null
}

/**
 * 一個在別處執行的工作目前的情況，供 [awaitWaitOutcome] 檢查：還沒完成、完成、被取消、失敗各自不同。
 *
 * @param operation 在等什麼。
 * @param future 工作。
 * @return 這次檢查的結果。
 */
internal fun <T> futureOutcome(operation: String, future: CompletableFuture<T>): AutotestWaitOutcome<T> = when {
    !future.isDone -> AutotestWaitOutcome.Pending("Not finished")
    future.isCancelled -> AutotestWaitOutcome.Failed("$operation was cancelled")
    else -> try {
        AutotestWaitOutcome.Ready(future.join())
    } catch (failure: CompletionException) {
        AutotestWaitOutcome.Failed("$operation failed: ${failure.cause ?: failure}")
    }
}

/** 兩次檢查之間的實際時間，約一個遊戲刻。只決定檢查的頻率，不決定結果。 */
internal val AUTOTEST_POLL_INTERVAL = 50.milliseconds

/**
 * 兩次檢查之間的暫停，見 [AUTOTEST_POLL_INTERVAL]。
 *
 * - 自動測試唯一的實際時間暫停：等待一律等明確的條件，經過的時間以遊戲刻計，刻加速時跟著變快。
 * - 程式檢查規則禁止自動測試的程式直接暫停或設時限，這裡是唯一的例外。
 */
@Suppress("AutotestTimedWait")
internal suspend fun autotestPollPause() = delay(AUTOTEST_POLL_INTERVAL)
