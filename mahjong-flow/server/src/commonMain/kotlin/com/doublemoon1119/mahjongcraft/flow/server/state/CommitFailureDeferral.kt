package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal.synchronizedOn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * 暫存交易提交之後才發生的嚴重錯誤，讓呼叫端先完成已提交交易的必要收尾，再把錯誤往外傳。
 *
 * 交易已經提交時，權威狀態不會回滾。通知提交的接收者若丟出不可隔離的錯誤，立刻往外丟會跳過結算呈現的交接
 * 與局間銜接，對局就停在已提交卻沒有收尾的狀態。協程情境中有這個容器時，[AuthoritativeStateStore] 改為記下錯誤、
 * 讓交易照常回傳，由 [deferringCommitFailures] 在收尾完成後丟出。
 */
internal class CommitFailureDeferral : AbstractCoroutineContextElement(Key) {
    /** 在協程情境中找出容器的鍵。 */
    companion object Key : CoroutineContext.Key<CommitFailureDeferral>

    /** 依發生順序記下的錯誤。 */
    private val failures = mutableListOf<Throwable>()

    /** 是否已記下任何錯誤。 */
    val hasFailures: Boolean
        get() = synchronizedOn(failures) { failures.isNotEmpty() }

    /**
     * 記下一個提交之後發生的錯誤。
     *
     * @param failure 不可隔離的錯誤。
     */
    fun record(failure: Throwable) {
        synchronizedOn(failures) { failures += failure }
    }

    /**
     * 把記下的錯誤附在協程取消的 suppressed 中，讓取消照常往外傳時仍留下這些錯誤。略過規則與 [rethrow] 相同，見 [attachSuppressedOnce]。
     *
     * @param cancelled 收尾過程中的協程取消。
     * @return 同一個取消例外。
     */
    fun attachTo(cancelled: CancellationException): CancellationException {
        cancelled.attachSuppressedOnce(synchronizedOn(failures) { failures.toList() })
        return cancelled
    }

    /**
     * 丟出最該讓呼叫端看到的錯誤。沒有記下的錯誤也沒有 [primary] 時不做任何事。
     *
     * - 有記下的錯誤時，最外層是第一個記下的錯誤，即使 [primary] 也是不可隔離的錯誤。記下的錯誤都不可隔離，呼叫端依最外層的型別
     *   判斷能否隔離，不能讓收尾的一般錯誤蓋過它。
     * - 其餘記下的錯誤依發生順序、再接著 [primary]，附在最外層的 suppressed 中。依參考身分略過最外層本身、重複出現的同一個錯誤，
     *   以及最外層原本就已附加的錯誤（例如同一個錯誤實例被重複使用），訊息相同但不是同一個實例的錯誤照樣保留。
     * - 沒有記下的錯誤時丟出 [primary]。
     *
     * @param primary 收尾過程本身丟出的錯誤。沒有時為 null。
     */
    fun rethrow(primary: Throwable? = null) {
        val recorded = synchronizedOn(failures) { failures.toList() }
        val outermost = recorded.firstOrNull() ?: primary ?: return
        outermost.attachSuppressedOnce(recorded.drop(1) + listOfNotNull(primary))
        throw outermost
    }

    /**
     * 收尾範圍結束時決定要丟出的錯誤。沒有記下的錯誤也沒有 [primary] 時不做任何事。
     *
     * - 呼叫端的協程已被取消時取消優先：記下的錯誤依發生順序、再接著 [primary]，附在取消上，再丟出這個取消。
     * - 沒有被取消時依 [rethrow] 的規則丟出。
     *
     * @param primary 收尾範圍本身丟出的一般錯誤。沒有時為 null。
     */
    suspend fun settle(primary: Throwable? = null) {
        if (primary == null && !hasFailures) return
        currentJobCancellation()?.let { cancelled ->
            attachTo(cancelled).attachSuppressedOnce(listOfNotNull(primary))
            throw cancelled
        }
        rethrow(primary)
    }
}

/**
 * 呼叫端的協程已被取消時取得它的取消例外。
 *
 * @return 取消例外。沒有被取消時為 null。
 */
@Suppress("SuspendFunSwallowedCancellation") // 取得的取消例外交給呼叫端附上記下的錯誤後丟出，取消沒有被吞掉。
private suspend fun currentJobCancellation(): CancellationException? = try {
    currentCoroutineContext().ensureActive()
    null
} catch (cancelled: CancellationException) {
    cancelled
}

/**
 * 在交易提交之後的嚴重錯誤延後到 [block] 結束才丟出的情境中執行 [block]。已經在這樣的情境中時直接執行。
 *
 * 會提交對局事實、提交後還有必要收尾的入口都在這個情境中執行，包含平台不經流程協調器直接呼叫的入口。
 * 範圍要包住提交與之後的收尾，否則提交通知的錯誤會在收尾之前往外丟。
 *
 * @param T [block] 的結果型別。
 * @param block 會提交交易並完成收尾的工作。
 * @return [block] 的結果。期間有記下的錯誤時不回傳，改為丟出錯誤：呼叫端已被取消時丟出附上這些錯誤的取消，否則優先順序見
 *   [CommitFailureDeferral.settle]。[block] 以取消結束時，記下的錯誤附在同一個取消上往外傳。
 */
@Suppress("SuspendFunSwallowedCancellation") // 取消時先把記下的錯誤附在取消例外上，再把同一個取消往外丟，取消沒有被吞掉。
suspend fun <T> deferringCommitFailures(block: suspend () -> T): T {
    if (currentCoroutineContext()[CommitFailureDeferral] != null) return block()
    val deferral = CommitFailureDeferral()
    val result = try {
        withContext(deferral) { block() }
    } catch (cancelled: CancellationException) {
        throw deferral.attachTo(cancelled)
    } catch (failure: Throwable) {
        deferral.settle(primary = failure)
        throw failure
    }
    deferral.settle()
    return result
}

/**
 * 依序把 [failures] 附在這個錯誤的 suppressed 中，依參考身分略過這個錯誤本身、清單中重複出現的同一個錯誤，以及原本就已附加的錯誤。
 * 訊息相同但不是同一個實例的錯誤照樣附加。
 *
 * 同一個錯誤實例可能同時被其他範圍附加錯誤，讀取既有的附加錯誤與附加新錯誤在同一段同步內完成。
 *
 * @param failures 要附加的錯誤，依發生順序排列。
 */
internal fun Throwable.attachSuppressedOnce(failures: List<Throwable>) {
    synchronizedOn(this) {
        val attached = suppressedExceptions.toMutableList()
        failures.forEach { failure ->
            if (failure !== this && attached.none { it === failure }) {
                attached += failure
                addSuppressed(failure)
            }
        }
    }
}
