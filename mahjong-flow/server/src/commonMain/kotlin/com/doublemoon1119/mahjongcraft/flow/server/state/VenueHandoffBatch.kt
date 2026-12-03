package com.doublemoon1119.mahjongcraft.flow.server.state

import kotlinx.coroutines.CompletableDeferred
import kotlin.concurrent.Volatile

/**
 * 一次寫入登記的交接步驟。
 *
 * @property name 步驟名稱，用於診斷。
 * @property onAbandoned 步驟從未開始時至多呼叫一次的回呼。
 * @property action 交接步驟。
 */
internal class VenueHandoffStep(
    val name: String,
    val onAbandoned: (() -> Unit)?,
    val action: suspend () -> Unit,
) {
    /** 步驟是否已取得開始資格。只由執行這批交接的協程讀寫。 */
    var started = false
}

/**
 * 一次寫入的交接批次。
 *
 * - 持有者在取得序列後建立，接在同場地上一批之後；步驟在寫入期間登記，寫入結束時凍結。
 * - [ready] 在這一批與之前所有批次都已結算後完成，下一批等它完成才開始。
 *
 * @property previous 同場地上一批的 [ready]。沒有上一批時為 null。
 */
internal class VenueHandoffBatch(val previous: CompletableDeferred<Unit>?) {
    /** 這一批與之前所有批次都已結算。沒有父 Job，只由這一批的結算完成。 */
    val ready = CompletableDeferred<Unit>()

    /** 依登記順序排列的步驟。寫入期間由持有者新增，凍結後只由交接協程讀取。 */
    private val registered = mutableListOf<VenueHandoffStep>()

    /** 結算時交給接收點的錯誤，依發生順序。只由執行這批交接的協程讀寫。 */
    val failures = mutableListOf<Throwable>()

    /** 是否已凍結。 */
    @Volatile
    private var frozen = false

    /** 凍結後的步驟。 */
    val steps: List<VenueHandoffStep>
        get() {
            check(frozen) { "Handoff batch is still open" }
            return registered
        }

    /**
     * 新增一個步驟。
     *
     * @param step 要新增的步驟。
     * @throws IllegalStateException 批次已凍結。
     */
    fun add(step: VenueHandoffStep) {
        check(!frozen) { "Venue write has ended" }
        registered += step
    }

    /** 凍結批次，之後不再接受新增。 */
    fun freeze() {
        frozen = true
    }
}
