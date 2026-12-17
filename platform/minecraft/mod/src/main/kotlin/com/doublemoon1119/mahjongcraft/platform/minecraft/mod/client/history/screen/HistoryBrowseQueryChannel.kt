package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySummaryRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryRequestGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryRequestPriority
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryRequestSlot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryQueryTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * 歷史瀏覽一次只送一項查詢的通道：保留最新一項待送意圖，遵守條件合併與最短請求間隔，送出後等待回覆或逾時。
 *
 * - 所有操作必須在同一 client 執行緒。
 * - 意圖是否仍屬於目前條件、能否由快取滿足、收到回覆與逾時的處理，都交給 [Listener]。
 *
 * @property transport 有 requestId 配對的查詢傳輸。
 * @property scope 瀏覽自己的協程作用域。
 * @property now 判斷間隔的單調時間來源。
 * @property requestGate 讓查詢遵守伺服器公布的最短間隔。null 時不等待。
 * @property beforeDetailQuery 在詳細資料傳送前等待同 session 的其他唯讀查詢釋放配額。
 * @property closed 瀏覽是否已關閉。
 * @property listener 意圖檢查與回覆處理。
 */
internal class HistoryBrowseQueryChannel(
    private val transport: HistoryQueryTransport,
    private val scope: CoroutineScope,
    private val now: () -> Duration,
    private val requestGate: ClientHistoryRequestGate?,
    private val beforeDetailQuery: suspend () -> Unit,
    private val closed: () -> Boolean,
    private val listener: Listener,
) {
    /** 最後一次開始傳送的單調時間。 */
    private var lastSentAt: Duration? = null

    /** 尚未完成的唯一傳輸。 */
    var active: Active? = null
        private set

    /** 快速切換時只保留一項最新意圖。 */
    private var pending: Pending? = null

    /** 尚未開始傳送的條件合併／間隔等待。 */
    private var sendJob: Job? = null

    /** 唯一在途要求的等待上限工作。 */
    private var timeoutJob: Job? = null

    /** 目前伺服器公布的有效查詢間隔。 */
    val minimumInterval: Duration
        get() = transport.minimumInterval.value

    /** 沒有在途也沒有待送的查詢。 */
    val idle: Boolean
        get() = active == null && pending == null

    /** 待送的意圖。沒有時為 null。 */
    val pendingIntent: HistoryBrowseIntent?
        get() = pending?.intent

    /**
     * 判斷最近一次查詢是否仍在最短請求間隔內。
     *
     * @return 尚未達到下一次查詢時間時為 true。
     */
    fun isCoolingDown(): Boolean {
        val sentAt = lastSentAt ?: return false
        return now() < sentAt + minimumInterval
    }

    /** 丟棄待送的意圖與等待中的送出。 */
    fun clearPending() {
        pending = null
        sendJob?.cancel()
    }

    /**
     * 排入新的待送意圖，取代尚未送出的舊意圖。
     *
     * @param intent 欲查詢的內容及條件世代。
     * @param debounce 送出之前的條件合併時間。
     */
    fun submit(intent: HistoryBrowseIntent, debounce: Duration) {
        pending = Pending(intent, now() + debounce)
        schedule()
    }

    /** 等在途工作完成，並同時遵守條件合併與最短請求間隔。 */
    fun schedule() {
        sendJob?.cancel()
        if (active != null || closed()) return
        val next = pending ?: return
        val readyAt = maxOf(next.readyAt, lastSentAt?.plus(minimumInterval) ?: next.readyAt)
        sendJob = scope.launch {
            delay((readyAt - now()).coerceAtLeast(Duration.ZERO))
            if (closed() || active != null || pending !== next) return@launch
            pending = null
            dispatch(next.intent)
        }
    }

    /** 解除唯一在途工作，交還名額。 */
    fun release() {
        timeoutJob?.cancel()
        timeoutJob = null
        active?.slot?.settle()
        active = null
    }

    /** 取消在途工作並交還名額，丟棄待送意圖。 */
    fun cancelAll() {
        active?.let {
            transport.cancel(it.requestId)
            it.slot?.settle()
        }
        active = null
        pending = null
    }

    /**
     * 送出唯一查詢並啟動有界等待。傳輸的同步失敗也會即時處理。
     *
     * @param intent 仍有效的最新待送意圖。
     */
    private suspend fun dispatch(intent: HistoryBrowseIntent) {
        if (!listener.isCurrent(intent)) return
        if (listener.satisfyFromCache(intent)) return
        if (intent !is HistoryBrowseIntent.ListQuery) beforeDetailQuery()
        if (!listener.isCurrent(intent)) return
        val slot = requestGate?.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)
        if (!listener.isCurrent(intent)) {
            slot?.settle()
            return
        }
        lastSentAt = now()
        var requestId: String? = null
        try {
            requestId = send(intent)
        } finally {
            // 送出本身失敗時這筆查詢不會有回覆，當場交還名額。
            if (requestId == null) slot?.settle()
        }
        active = Active(requestId, intent, slot)
        timeoutJob = scope.launch {
            delay(HistoryBrowseTiming.responseTimeout)
            if (active?.requestId == requestId) {
                transport.cancel(requestId)
                listener.timedOut()
            }
        }
        listener.sent()
    }

    /**
     * 依查詢種類送出 [intent]。
     *
     * @param intent 要送出的查詢。
     * @return 傳輸分配的配對鍵。
     */
    private fun send(intent: HistoryBrowseIntent): String = when (intent) {
        is HistoryBrowseIntent.ListQuery -> transport.queryList(intent.query.toRequest(intent.cursor, intent.direction))
        is HistoryBrowseIntent.Summary -> transport.querySummary(HistorySummaryRequestDto("", intent.matchId, intent.query.scope))
        is HistoryBrowseIntent.RuleSettings -> transport.queryRuleSettings(HistoryRuleSettingsRequestDto("", intent.matchId, intent.query.scope))
        is HistoryBrowseIntent.RoundEvents -> transport.queryRoundEvents(intent.request())
        is HistoryBrowseIntent.RoundState -> transport.queryRoundState(intent.request())
        is HistoryBrowseIntent.ReplayStates -> transport.queryRoundState(intent.request())
        is HistoryBrowseIntent.ReplayEvents -> transport.queryRoundEvents(intent.request())
    }

    /** 通道交給瀏覽決定的檢查與回覆處理。 */
    interface Listener {
        /**
         * 意圖是否仍屬於有效的瀏覽與目前條件。
         *
         * @param intent 待送意圖。
         * @return 仍有效時為 true。
         */
        fun isCurrent(intent: HistoryBrowseIntent): Boolean

        /**
         * 以快取滿足意圖，不再送出查詢。
         *
         * @param intent 待送意圖。
         * @return 已由快取滿足時為 true。
         */
        fun satisfyFromCache(intent: HistoryBrowseIntent): Boolean

        /** 查詢已送出，傳輸可能已經有同步結果。 */
        fun sent()

        /** 在途查詢等不到回覆，已取消配對。 */
        fun timedOut()
    }

    /**
     * 最新待送的唯一意圖。
     *
     * @property intent 查詢內容。
     * @property readyAt 條件合併後最早可送出的單調時間。
     */
    private data class Pending(val intent: HistoryBrowseIntent, val readyAt: Duration)

    /**
     * 唯一在途工作。
     *
     * @property requestId 傳輸實際分配的配對鍵。
     * @property intent 該要求對應的條件及分頁目標。
     * @property slot 送出時取得的名額，收到回覆或放棄時交還。沒有共用送出 gate 時為 null。
     */
    data class Active(val requestId: String, val intent: HistoryBrowseIntent, val slot: ClientHistoryRequestSlot?)
}
