package com.doublemoon1119.mahjongcraft.flow.server.state

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * 暫存交易提交之後才發生的嚴重錯誤，讓呼叫端先完成已提交交易的必要收尾，再把錯誤往外傳。
 *
 * 交易已經提交時，權威狀態不會回滾。通知提交的接收者若丟出不可隔離的錯誤，立刻往外丟會跳過快照同步、結算呈現的交接
 * 與局間銜接，對局就停在已提交卻沒有收尾的狀態。協程情境中有這個容器時，[AuthoritativeStateStore] 改為記下錯誤、
 * 讓交易照常回傳，由 [deferringCommitFailures] 在收尾完成後丟出。
 */
internal class CommitFailureDeferral : AbstractCoroutineContextElement(Key) {
    /** 在協程情境中找出容器的鍵。 */
    companion object Key : CoroutineContext.Key<CommitFailureDeferral>

    /** 依發生順序記下的錯誤。 */
    private val failures = mutableListOf<Throwable>()

    /**
     * 記下一個提交之後發生的錯誤。
     *
     * @param failure 不可隔離的錯誤。
     */
    fun record(failure: Throwable) {
        synchronized(failures) { failures += failure }
    }

    /**
     * 把記下的錯誤附在協程取消的 suppressed 中，讓取消照常往外傳時仍留下這些錯誤。
     *
     * @param cancelled 收尾過程中的協程取消。
     * @return 同一個取消例外。
     */
    fun attachTo(cancelled: CancellationException): CancellationException {
        synchronized(failures) { failures.toList() }.forEach(cancelled::addSuppressed)
        return cancelled
    }

    /**
     * 丟出記下的第一個錯誤，其餘附在它的 suppressed 中。沒有錯誤時不做任何事。
     *
     * @param primary 收尾過程本身丟出的錯誤。有的話優先丟出它，記下的錯誤都附在它的 suppressed 中。
     */
    fun rethrow(primary: Throwable? = null) {
        val recorded = synchronized(failures) { failures.toList() }
        val first = primary ?: recorded.firstOrNull() ?: return
        recorded.filter { it !== first }.forEach(first::addSuppressed)
        throw first
    }
}

/**
 * 在交易提交之後的嚴重錯誤延後到 [block] 結束才丟出的情境中執行 [block]。已經在這樣的情境中時直接執行。
 *
 * @param T [block] 的結果型別。
 * @param block 會提交交易並完成收尾的工作。
 * @return [block] 的結果。期間有記下的錯誤時不回傳，改為丟出錯誤。
 */
@Suppress("SuspendFunSwallowedCancellation") // 取消時先把記下的錯誤附在取消例外上，再把同一個取消往外丟，取消沒有被吞掉。
internal suspend fun <T> deferringCommitFailures(block: suspend () -> T): T {
    if (currentCoroutineContext()[CommitFailureDeferral] != null) return block()
    val deferral = CommitFailureDeferral()
    val result = try {
        withContext(deferral) { block() }
    } catch (cancelled: CancellationException) {
        throw deferral.attachTo(cancelled)
    } catch (failure: Throwable) {
        deferral.rethrow(primary = failure)
        throw failure
    }
    deferral.rethrow()
    return result
}
