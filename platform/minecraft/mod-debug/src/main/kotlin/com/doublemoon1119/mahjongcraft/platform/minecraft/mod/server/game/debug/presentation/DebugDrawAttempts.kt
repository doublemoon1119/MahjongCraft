package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ExhaustiveDrawPublication
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import kotlin.uuid.Uuid

/**
 * 自動測試等待的一次流局演出：測試先登記一次嘗試，之後第一個身分相同的 [ExhaustiveDrawPublication] 綁定這次嘗試，
 * 這次嘗試的故障只對綁定的演出觸發，觀察也只記綁定的演出。
 *
 * - 每張桌子同時最多一次嘗試。
 * - 綁定之後身分相同的演出記為重複，身分不同的演出另外記下，交給測試判斷。
 * - 通知可能在伺服器執行緒以外到達，所有狀態以這個物件同步。
 *
 * @property busyTracker 讀取演出本體結束時桌子尚未完成的忙碌標記。
 */
internal class DebugDrawAttempts(private val busyTracker: TablePresentationBusyTracker) : WinPresentationProbe {
    /** 各桌目前登記的嘗試。 */
    private val attempts = mutableMapOf<Uuid, Attempt>()

    /**
     * 登記一次嘗試。
     *
     * @param key 要等待的流局。
     * @param suppressCapture 綁定的演出交接時是否不擷取結果票據。
     * @param preparationFault 綁定的演出準備時是否丟一般例外。
     * @return 這次嘗試。
     * @throws IllegalStateException 這張桌子已有登記的嘗試時。
     */
    @Synchronized
    fun arm(key: DebugDrawAttemptKey, suppressCapture: Boolean = false, preparationFault: Boolean = false): DebugDrawAttempt {
        check(key.tableId !in attempts) { "A draw attempt is already armed for table ${key.tableId}" }
        val attempt = Attempt(key = key, suppressCapture = suppressCapture, preparationFault = preparationFault)
        attempts[key.tableId] = attempt
        return DebugDrawAttempt(attempt)
    }

    /**
     * 讀取一次嘗試目前的觀察。
     *
     * @param attempt 嘗試。
     * @return 呼叫當下的副本。
     */
    @Synchronized
    fun observe(attempt: DebugDrawAttempt): DebugDrawAttemptObservation = attempt.state.observe(closed = !isArmed(attempt.state))

    /**
     * 結束一次嘗試，並取結束當下的觀察。結束與讀取之間不會再記下任何演出。
     *
     * @param attempt 嘗試。
     * @return 結束當下的副本。嘗試在這之前已被結束或清掉時，[DebugDrawAttemptObservation.closed] 為 true。
     */
    @Synchronized
    fun closeAndObserve(attempt: DebugDrawAttempt): DebugDrawAttemptObservation {
        val observation = observe(attempt)
        close(attempt)
        return observation
    }

    /**
     * 嘗試是否仍是它那張桌子目前登記的嘗試。呼叫端必須持有這個物件的鎖。
     *
     * @param state 嘗試的狀態。
     * @return 仍是時為 true。
     */
    private fun isArmed(state: Attempt): Boolean = attempts[state.key.tableId] === state

    /**
     * 結束一次嘗試，之後的演出不再記到它。已結束時什麼都不做；不影響同一張桌子之後登記的嘗試。
     *
     * @param attempt 嘗試。
     */
    @Synchronized
    fun close(attempt: DebugDrawAttempt) {
        val tableId = attempt.state.key.tableId
        if (attempts[tableId] === attempt.state) attempts -= tableId
    }

    /**
     * 清掉桌子登記的嘗試。
     *
     * @param tableId 牌桌。
     */
    @Synchronized
    fun clear(tableId: Uuid) {
        attempts -= tableId
    }

    @Synchronized
    override fun exhaustiveDrawScheduled(publication: ExhaustiveDrawPublication) {
        val attempt = attempts[publication.tableId] ?: return
        when {
            !attempt.key.matches(publication) -> attempt.others += publication
            attempt.bound == null -> attempt.bound = publication
            else -> attempt.duplicates += publication
        }
    }

    @Synchronized
    override fun exhaustiveDrawStarted(publication: ExhaustiveDrawPublication) {
        boundAttempt(publication)?.started = true
    }

    @Synchronized
    override fun suppressesExhaustiveDrawCapture(publication: ExhaustiveDrawPublication): Boolean {
        val attempt = boundAttempt(publication) ?: return false
        if (attempt.suppressCapture) attempt.captureSuppressed = true
        return attempt.suppressCapture
    }

    override fun beforeExhaustiveDrawPreparation(publication: ExhaustiveDrawPublication) {
        val fire = synchronized(this) {
            val attempt = boundAttempt(publication) ?: return
            attempt.preparations++
            (attempt.preparationFault && !attempt.preparationFaultFired).also { if (it) attempt.preparationFaultFired = true }
        }
        if (fire) throw IllegalStateException(PREPARATION_FAULT_MESSAGE)
    }

    override fun exhaustiveDrawBodyEnded(publication: ExhaustiveDrawPublication) {
        val pending = busyTracker.pendingOperations(publication.tableId)
        synchronized(this) { boundAttempt(publication)?.bodyEndPendingOperations = pending }
    }

    @Synchronized
    override fun exhaustiveDrawFinished(publication: ExhaustiveDrawPublication, outcome: ExhaustiveDrawOutcome) {
        boundAttempt(publication)?.outcome = outcome
    }

    @Synchronized
    override fun exhaustiveDrawPublicationFailed(tableId: Uuid, failure: Throwable) {
        attempts[tableId]?.let { it.publicationFailure = it.publicationFailure ?: failure }
    }

    /**
     * 綁定 [publication] 這個物件的嘗試。呼叫端必須持有這個物件的鎖。
     *
     * @param publication 演出。
     * @return 嘗試。這個演出不是任何嘗試綁定的那一個時為 null。
     */
    private fun boundAttempt(publication: ExhaustiveDrawPublication): Attempt? = attempts[publication.tableId]?.takeIf { it.bound === publication }

    /**
     * 一次嘗試的狀態。欄位只在持有 [DebugDrawAttempts] 的鎖時讀寫。
     *
     * @property key 要等待的流局。
     * @property suppressCapture 綁定的演出交接時是否不擷取結果票據。
     * @property preparationFault 綁定的演出準備時是否丟一般例外。
     */
    class Attempt(val key: DebugDrawAttemptKey, val suppressCapture: Boolean, val preparationFault: Boolean) {
        /** 綁定的演出。以物件本身比對（見 [ExhaustiveDrawPublication]），身分相同的另一個演出不算。 */
        var bound: ExhaustiveDrawPublication? = null

        /** 綁定之後身分相同的演出。 */
        val duplicates = mutableListOf<ExhaustiveDrawPublication>()

        /** 這張桌子身分不同的演出。 */
        val others = mutableListOf<ExhaustiveDrawPublication>()

        /** 排定時、建立演出之前丟出的例外，只記第一個。 */
        var publicationFailure: Throwable? = null

        /** 綁定的演出的工作是否開始過。 */
        var started = false

        /** 是否不擷取過結果票據。 */
        var captureSuppressed = false

        /** 綁定的演出執行準備的次數。 */
        var preparations = 0

        /** 準備的故障是否觸發過。 */
        var preparationFaultFired = false

        /** 綁定的演出本體結束時尚未完成的忙碌標記。本體沒有走到確認局之後時為 null。 */
        var bodyEndPendingOperations: List<String>? = null

        /** 綁定的演出的結果。還沒有結果時為 null。 */
        var outcome: ExhaustiveDrawOutcome? = null

        /**
         * 取目前狀態的副本。
         *
         * @param closed 嘗試是否已結束或被清掉。
         * @return 副本。
         */
        fun observe(closed: Boolean): DebugDrawAttemptObservation = DebugDrawAttemptObservation(
            closed = closed,
            bound = bound,
            duplicates = duplicates.toList(),
            others = others.toList(),
            publicationFailure = publicationFailure,
            started = started,
            captureSuppressed = captureSuppressed,
            preparations = preparations,
            preparationFaultFired = preparationFaultFired,
            bodyEndPendingOperations = bodyEndPendingOperations,
            outcome = outcome,
        )
    }

    /** [PREPARATION_FAULT_MESSAGE] 所在的伴生物件。 */
    companion object {
        /** 注入的準備故障的訊息。 */
        const val PREPARATION_FAULT_MESSAGE = "Autotest preparation fault"
    }
}

/**
 * 一次流局演出的身分。
 *
 * @property tableId 牌桌。
 * @property loadGeneration 權威狀態的載入代數。
 * @property matchId 場次。
 * @property openingGeneration 開局世代。
 * @property roundSerial 局。
 */
internal data class DebugDrawAttemptKey(
    val tableId: Uuid,
    val loadGeneration: Long,
    val matchId: Uuid,
    val openingGeneration: Long,
    val roundSerial: Int,
) {
    /**
     * 演出是否屬於這個身分。
     *
     * @param publication 演出。
     * @return 屬於時為 true。
     */
    fun matches(publication: ExhaustiveDrawPublication): Boolean = publication.tableId == tableId &&
        publication.loadGeneration == loadGeneration &&
        publication.matchId == matchId &&
        publication.openingGeneration == openingGeneration &&
        publication.roundSerial == roundSerial
}

/**
 * [DebugDrawAttempts.arm] 交給測試的嘗試，只能交回同一個 [DebugDrawAttempts] 使用。
 *
 * @property state 嘗試的狀態。
 */
internal class DebugDrawAttempt(val state: DebugDrawAttempts.Attempt)

/**
 * 一次嘗試在讀取當下的副本。
 *
 * @property closed 嘗試是否已結束或被清掉（例如牌桌的對局結束時）。之後的演出與結果都不再記到它。
 * @property bound 綁定的演出。還沒綁定時為 null。
 * @property duplicates 綁定之後身分相同的演出。
 * @property others 這張桌子身分不同的演出。
 * @property publicationFailure 排定時、建立演出之前丟出的例外。
 * @property started 綁定的演出的工作是否開始過。
 * @property captureSuppressed 是否不擷取過結果票據。
 * @property preparations 綁定的演出執行準備的次數。
 * @property preparationFaultFired 準備的故障是否觸發過。
 * @property bodyEndPendingOperations 綁定的演出本體結束時尚未完成的忙碌標記。
 * @property outcome 綁定的演出的結果。
 */
internal data class DebugDrawAttemptObservation(
    val closed: Boolean,
    val bound: ExhaustiveDrawPublication?,
    val duplicates: List<ExhaustiveDrawPublication>,
    val others: List<ExhaustiveDrawPublication>,
    val publicationFailure: Throwable?,
    val started: Boolean,
    val captureSuppressed: Boolean,
    val preparations: Int,
    val preparationFaultFired: Boolean,
    val bodyEndPendingOperations: List<String>?,
    val outcome: ExhaustiveDrawOutcome?,
)
