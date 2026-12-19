package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** 歷史查詢的前景與背景送出優先級。 */
internal enum class ClientHistoryRequestPriority {
    /** 玩家目前操作的列表、摘要與牌面查詢。 */
    FOREGROUND,

    /** 畫面等待保存狀態的背景輪詢。 */
    BACKGROUND,
}

/**
 * 同一 client 連線共用的歷史查詢送出順序。前景查詢與保存狀態輪詢不可各自繞過它。
 *
 * - 一次只有一筆查詢在途：伺服器對每位玩家同時只接受一筆，在途時的下一筆會被拒絕。
 * - 下一筆從上一筆交還名額（收到回覆或放棄等待，見 [ClientHistoryRequestSlot.settle]）之後再等公布的間隔才送出。
 *   伺服器接受上一筆的時刻一定早於回覆送達，所以它量到的兩次接受間隔不會短於限制，不受伺服器處理的快慢影響。
 * - 前景查詢等待時，背景輪詢不插隊。
 * - 連線工作階段改變時，上一個工作階段的在途名額與間隔不再適用。
 *
 * @property minimumInterval 目前連線公布的最短查詢間隔。
 * @property now 每次讀取都取當下真實時間的單調時間來源。伺服器以真實時間量測間隔，只在 tick 時前進的時鐘會把交還名額的時刻記得太早，
 *   下一筆就可能在伺服器量到的間隔還不夠時送出。
 * @property sessionRevision 目前 client 連線工作階段版本。
 */
internal class ClientHistoryRequestGate(
    private val minimumInterval: () -> Duration,
    private val now: () -> Duration,
    private val sessionRevision: () -> Long,
) {
    /** 保護以下狀態。區段內不掛起。 */
    private val lock = Any()

    /** 目前在途的名額。 */
    private var inFlight: ClientHistoryRequestSlot? = null

    /** 最近一次交還名額的單調時間。 */
    private var lastSettledAt: Duration? = null

    /** 正在等待送出的前景查詢數量。背景輪詢不得插隊。 */
    private var foregroundWaiters: Int = 0

    /** 最近觀察到的連線工作階段版本。 */
    private var observedSessionRevision: Long = sessionRevision()

    /** 狀態改變時喚醒等待者，避免忙等。 */
    private val signal = MutableStateFlow(0L)

    /**
     * 等到可以送出下一筆查詢，並取得它的名額。呼叫端收到回覆或放棄等待時必須交還名額。
     *
     * @param priority 本次查詢的前景或背景優先級。
     * @return 這筆查詢的名額。
     */
    suspend fun awaitSendSlot(priority: ClientHistoryRequestPriority): ClientHistoryRequestSlot {
        if (priority == ClientHistoryRequestPriority.FOREGROUND) synchronized(lock) { foregroundWaiters++ }
        try {
            while (true) {
                val observedSignal = signal.value
                when (val decision = decide(priority)) {
                    is Decision.Granted -> return decision.slot
                    is Decision.Wait -> withTimeoutOrNull(decision.remaining.coerceAtLeast(1.milliseconds)) { signal.first { it != observedSignal } }
                    Decision.Blocked -> signal.first { it != observedSignal }
                }
            }
        } finally {
            if (priority == ClientHistoryRequestPriority.FOREGROUND) {
                withContext(NonCancellable) {
                    synchronized(lock) { foregroundWaiters-- }
                    signal.value++
                }
            }
        }
    }

    /**
     * 判斷這次等待的結果，可以送出時登記名額。
     *
     * @param priority 本次查詢的優先級。
     * @return 判斷結果。
     */
    private fun decide(priority: ClientHistoryRequestPriority): Decision = synchronized(lock) {
        observeSession()
        when {
            priority == ClientHistoryRequestPriority.BACKGROUND && foregroundWaiters > 0 -> Decision.Blocked

            inFlight != null -> Decision.Blocked

            else -> {
                val remaining = (lastSettledAt?.plus(minimumInterval()) ?: now()) - now()
                if (remaining > Duration.ZERO) {
                    Decision.Wait(remaining)
                } else {
                    Decision.Granted(ClientHistoryRequestSlot(::settle).also { inFlight = it })
                }
            }
        }
    }

    /**
     * 交還 [slot]：仍是在途的名額時記下交還時間並喚醒等待者。
     *
     * @param slot 交還的名額。
     */
    private fun settle(slot: ClientHistoryRequestSlot) {
        val released = synchronized(lock) {
            (inFlight === slot).also { current ->
                if (current) {
                    inFlight = null
                    lastSettledAt = now()
                }
            }
        }
        if (released) signal.value++
    }

    /** 連線工作階段改變時丟掉上一個工作階段的名額與間隔。只在持有 [lock] 時呼叫。 */
    private fun observeSession() {
        val revision = sessionRevision()
        if (revision == observedSessionRevision) return
        observedSessionRevision = revision
        inFlight = null
        lastSettledAt = null
        signal.value++
    }

    /** 一次等待的判斷結果。 */
    private sealed interface Decision {
        /**
         * 可以送出。
         *
         * @property slot 登記的名額。
         */
        class Granted(val slot: ClientHistoryRequestSlot) : Decision

        /**
         * 間隔還沒到。
         *
         * @property remaining 還要等的時間。
         */
        class Wait(val remaining: Duration) : Decision

        /** 等狀態改變，例如在途的查詢交還名額，或前景查詢送出。 */
        data object Blocked : Decision
    }
}
