package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 一次停止世界的收尾進度，決定權威寫入結束之後能不能清除衍生的 session 狀態（計時器、離線暫停與場地歸屬）。
 *
 * - 應用作用域的工作確認全部結束之後才結算計時器；沒有確認時不結算，計時器沿用存檔裡的狀態，下次載入時還原。
 * - 只有工作全部結束、每一場的計時器都已結算、場地寫入已確認排空，而且權威寫入已確認結束時，才清除；否則衍生狀態隨世界作用域丟棄。
 * - 各步驟可能在不同的停止階段執行，旗標以原子方式記錄。
 * - 等待工作結束、結算計時器的逐場流程與它的時限都在 [waitDispatcher] 上執行；每一場的結算工作在呼叫端交給 `settleAll`
 *   的情境執行。停止流程所在的主執行緒調度器的時間跟著遊戲 tick 走，停止期間不前進，時限不會到期；卡住主執行緒的工作也會擋住外層的時限。
 *
 * @property waitDispatcher 時間照現實流逝、只用來等待的調度器，不是伺服器主執行緒。
 */
internal class SessionStopProgress(private val waitDispatcher: CoroutineDispatcher) {
    /** 記錄沒有確認完成的步驟。 */
    private val logger = mahjongCraftLogger(SessionStopProgress::class)

    /** 應用作用域的工作已確認全部結束。 */
    private val applicationWorkQuiescent = AtomicBoolean(false)

    /** 每一場的計時器都已確認結算。 */
    private val timersSettled = AtomicBoolean(false)

    /** 權威寫入已確認結束：每一個發布許可都在時限內撤銷，權威狀態已退休。 */
    private val authorityRetired = AtomicBoolean(false)

    /** 應用作用域的工作是否已確認全部結束。 */
    val isApplicationWorkQuiescent: Boolean get() = applicationWorkQuiescent.get()

    /**
     * 停止應用作用域並記錄它的工作是否全部結束。
     *
     * 准入沒有確實關閉時（停止柵欄失敗）仍等待與取消，但不記為全部結束：等待期間可能有新的工作加入，沒有被等到。
     *
     * @param scope 這個世界的應用作用域。
     * @param admissionClosed 這個作用域的准入已確實關閉。
     * @param timeout 等待工作自行結束的上限。
     * @param cancellationGrace 要求取消之後，再等工作結束的上限。
     */
    suspend fun shutdownApplicationWork(
        scope: AppCoroutineScope,
        admissionClosed: Boolean,
        timeout: Duration,
        cancellationGrace: Duration,
    ) {
        val finished = withContext(waitDispatcher) { scope.shutdown(timeout = timeout, cancellationGrace = cancellationGrace) }
        when {
            !finished -> logger.error("Application work did not finish after cancellation; timers stay as saved and session state is discarded with the world scope")
            !admissionClosed -> logger.error("Application admission was not confirmed closed; timers stay as saved and session state is discarded with the world scope")
            else -> applicationWorkQuiescent.set(true)
        }
    }

    /** 記下權威寫入已確認結束。 */
    fun markAuthorityRetired() {
        authorityRetired.set(true)
    }

    /**
     * 應用作用域的工作已全部結束時結算計時器，並記錄是否每一場都已結算。工作沒有結束時不結算。
     *
     * @param settleAll 結算所有場地的計時器，回傳未結算的場地。
     */
    suspend fun settleTimers(settleAll: suspend () -> Set<Uuid>) {
        if (!applicationWorkQuiescent.get()) return
        val unsettled = withContext(waitDispatcher) { settleAll() }
        if (unsettled.isEmpty()) {
            timersSettled.set(true)
        } else {
            logger.error("Decision timers of {} table(s) were not settled; session state is discarded with the world scope", unsettled.size)
        }
    }

    /**
     * 是否能清除衍生的 session 狀態。
     *
     * @param venueWritesDrained 場地寫入已確認關閉並排空。
     * @return 工作已全部結束、計時器都已結算、權威寫入已確認結束，而且 [venueWritesDrained] 為 true 時為 true。
     */
    fun canClearInPlace(venueWritesDrained: Boolean): Boolean = venueWritesDrained && applicationWorkQuiescent.get() && timersSettled.get() && authorityRetired.get()
}
