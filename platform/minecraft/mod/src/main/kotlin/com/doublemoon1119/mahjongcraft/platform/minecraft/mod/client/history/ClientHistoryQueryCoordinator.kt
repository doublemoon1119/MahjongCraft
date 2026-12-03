package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history

import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryListRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryListResponseDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRoundEventsRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRoundEventsResponseDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRoundPositionDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRoundStateRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRoundStateResponseDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRuleSettingsRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryRuleSettingsResponseDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistorySummaryRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistorySummaryResponseDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RejectedReply
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.serializer
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 將歷史要求與反應式結果配對，不訂閱資料庫也不定期查詢。
 *
 * @property sender 實際傳送線路 DTO 的平台邊界。
 * @property settings 目前連線伺服器公布的查詢間隔。
 */
class ClientHistoryQueryCoordinator(
    private val sender: HistoryQuerySender,
    private val settings: ClientHistoryQuerySettings,
) : HistoryQueryTransport {
    /** 記錄查詢送不出去的 logger。 */
    private val logger = mahjongCraftLogger(ClientHistoryQueryCoordinator::class)

    /** 只接受目前連線最新要求的回應。 */
    private val correlation = HistoryQueryCorrelation()

    /** 已接受清單／摘要與角色資料的配對鍵，不由角色封包自行宣稱授權。 */
    private val characterRequests = linkedMapOf<String, Set<String>>()

    /**
     * 檢查附帶外觀確實屬於這個連線已接受的清單或摘要。
     *
     * @param requestId 清單或摘要配對鍵。
     * @param matchId 已授權場次。
     * @return 配對一致時為 true。
     */
    fun acceptsCharacterAppearance(requestId: String, matchId: String): Boolean = matchId in characterRequests[requestId].orEmpty()

    /** 目前單局事件要求的內容選擇器，用於拒絕同 request ID 的錯誤回覆。 */
    private var pendingRoundEvents: HistoryRoundEventsRequestDto? = null

    /** 目前單局桌況要求的內容選擇器，用於拒絕同 request ID 的錯誤回覆。 */
    private var pendingRoundState: HistoryRoundStateRequestDto? = null

    /** 主執行緒更新的最新結果。 */
    private val mutableState = MutableStateFlow<ClientHistoryQueryState>(ClientHistoryQueryState.Idle)

    /** 目前連線／世界工作階段版本。 */
    private val mutableSessionRevision = MutableStateFlow(0L)

    /** 可供歷史呈現消費的唯讀狀態。 */
    override val state: StateFlow<ClientHistoryQueryState> = mutableState.asStateFlow()

    /** 可供外部辨識工作階段變更的唯讀版本。 */
    override val sessionRevision: StateFlow<Long> = mutableSessionRevision.asStateFlow()

    /** 目前連線有效的查詢冷卻。 */
    override val minimumInterval: StateFlow<Duration> = settings.minimumInterval

    /**
     * 送出新清單要求並使舊條件的回覆失效。
     *
     * @param request 查詢條件。配對 ID 由此處替換成唯一值。
     * @return 此次要求的配對識別碼，即使傳送失敗仍回傳。
     */
    override fun queryList(request: HistoryListRequestDto): String {
        val pending = request.copy(requestId = Uuid.random().toString())
        return begin(pending.requestId, HistoryQueryKind.LIST) { sender.sendList(pending) }
    }

    /**
     * 送出單場摘要要求並使舊選取的回覆失效。
     *
     * @param request 目標對局與查閱範圍。
     * @return 此次要求的配對識別碼，即使傳送失敗仍回傳。
     */
    override fun querySummary(request: HistorySummaryRequestDto): String {
        val pending = request.copy(requestId = Uuid.random().toString())
        return begin(pending.requestId, HistoryQueryKind.SUMMARY) { sender.sendSummary(pending) }
    }

    /**
     * 送出單場規則設定要求並使舊選取的回覆失效。
     *
     * @param request 目標對局與查閱範圍。
     * @return 此次要求的配對識別碼。
     */
    override fun queryRuleSettings(request: HistoryRuleSettingsRequestDto): String {
        val pending = request.copy(requestId = Uuid.random().toString())
        return begin(pending.requestId, HistoryQueryKind.RULE_SETTINGS) { sender.sendRuleSettings(pending) }
    }

    /**
     * 傳送單局事件頁要求。
     *
     * @param request 目標對局、局序號及事件頁選擇器。
     * @return 此次要求的配對識別碼。
     */
    override fun queryRoundEvents(request: HistoryRoundEventsRequestDto): String {
        val pending = request.copy(requestId = Uuid.random().toString())
        pendingRoundEvents = pending
        pendingRoundState = null
        return begin(pending.requestId, HistoryQueryKind.ROUND_EVENTS) { sender.sendRoundEvents(pending) }
    }

    /**
     * 傳送單局桌況要求。
     *
     * @param request 目標對局、局序號及局內位置。
     * @return 此次要求的配對識別碼。
     */
    override fun queryRoundState(request: HistoryRoundStateRequestDto): String {
        val pending = request.copy(requestId = Uuid.random().toString())
        pendingRoundState = pending
        pendingRoundEvents = null
        return begin(pending.requestId, HistoryQueryKind.ROUND_STATE) { sender.sendRoundState(pending) }
    }

    /**
     * 套用最新清單回應。過期或重複回應不更新狀態。
     *
     * @param response 伺服器線路回應。
     */
    fun applyList(response: HistoryListResponseDto) {
        if (correlation.complete(response.requestId, HistoryQueryKind.LIST)) {
            if (characterRequests.size >= 16) characterRequests.remove(characterRequests.keys.first())
            characterRequests[response.requestId] = response.entries.map { it.matchId }.toSet()
            mutableState.value = ClientHistoryQueryState.ListResult(response)
        }
    }

    /**
     * 套用最新摘要回應。過期或重複回應不更新狀態。
     *
     * @param response 伺服器線路回應。
     */
    fun applySummary(response: HistorySummaryResponseDto) {
        if (correlation.complete(response.requestId, HistoryQueryKind.SUMMARY)) {
            response.detail?.summary?.matchId?.let { matchId ->
                if (characterRequests.size >= 16) characterRequests.remove(characterRequests.keys.first())
                characterRequests[response.requestId] = setOf(matchId)
            }
            mutableState.value = ClientHistoryQueryState.SummaryResult(response)
        }
    }

    /**
     * 套用最新規則設定回應。過期或重複回應不更新狀態。
     *
     * @param response 伺服器線路回應。
     */
    fun applyRuleSettings(response: HistoryRuleSettingsResponseDto) {
        if (correlation.complete(response.requestId, HistoryQueryKind.RULE_SETTINGS)) {
            mutableState.value = ClientHistoryQueryState.RuleSettingsResult(response)
        }
    }

    /**
     * 套用目前單局事件回覆。配對識別碼、查詢種類、對局、局序號或起始交易索引不符時忽略。
     *
     * @param response 伺服器線路回應。
     */
    fun applyRoundEvents(response: HistoryRoundEventsResponseDto) {
        val expected = pendingRoundEvents
        if (expected != null &&
            response.requestId == expected.requestId &&
            RoundEventsTarget.of(response) == RoundEventsTarget.of(expected) &&
            correlation.complete(response.requestId, HistoryQueryKind.ROUND_EVENTS)
        ) {
            pendingRoundEvents = null
            mutableState.value = ClientHistoryQueryState.RoundEventsResult(response)
        }
    }

    /**
     * 套用目前單局桌況回覆。配對識別碼、查詢種類、對局、局序號或局內位置不符時忽略。
     *
     * @param response 伺服器線路回應。
     */
    fun applyRoundState(response: HistoryRoundStateResponseDto) {
        val expected = pendingRoundState
        if (expected != null &&
            response.requestId == expected.requestId &&
            RoundStateTarget.of(response) == RoundStateTarget.of(expected) &&
            correlation.complete(response.requestId, HistoryQueryKind.ROUND_STATE)
        ) {
            pendingRoundState = null
            mutableState.value = ClientHistoryQueryState.RoundStateResult(response)
        }
    }

    /**
     * 某種回應過大或無法解碼而被丟棄時，結束它所屬的要求。
     *
     * 和正常回應用同樣的條件核對：識別碼與種類相符，單局事件與單局桌況另外核對對局、局序號與局內位置。下列情況不更動
     * 目前的要求，由逾時處理：
     * - 讀不出識別碼或任何一個核對用的欄位。
     * - 核對用的欄位和目前要求不同。
     * - 回應屬於已經結束的舊要求。
     *
     * @param kind 被丟棄的回應種類。
     * @param reply 從回應讀出的最上層欄位。讀不出來時為 null。
     */
    internal fun rejectResponse(kind: HistoryQueryKind, reply: RejectedReply?) {
        val requestId = reply?.requestId ?: return
        val targetMatches = when (kind) {
            HistoryQueryKind.ROUND_EVENTS -> pendingRoundEvents.let { it != null && RoundEventsTarget.of(reply) == RoundEventsTarget.of(it) }
            HistoryQueryKind.ROUND_STATE -> pendingRoundState.let { it != null && RoundStateTarget.of(reply) == RoundStateTarget.of(it) }
            HistoryQueryKind.LIST, HistoryQueryKind.SUMMARY, HistoryQueryKind.RULE_SETTINGS -> true
        }
        if (!targetMatches || !correlation.complete(requestId, kind)) return
        pendingRoundEvents = null
        pendingRoundState = null
        mutableState.value = ClientHistoryQueryState.Unreadable(requestId)
    }

    /**
     * 只取消識別碼相符的待回應要求，不推進工作階段版本。
     *
     * @param requestId 要取消的要求識別碼。
     * @return 是否取消了目前仍待回應且識別碼相符的要求。
     */
    override fun cancel(requestId: String): Boolean {
        if (!correlation.cancel(requestId)) return false
        pendingRoundEvents = null
        pendingRoundState = null
        mutableState.value = ClientHistoryQueryState.Idle
        return true
    }

    /** 世界或連線切換時清除配對與資料，不接受原連線的回應。 */
    fun clear() {
        settings.reset()
        characterRequests.clear()
        correlation.clear()
        pendingRoundEvents = null
        pendingRoundState = null
        mutableSessionRevision.value += 1L
        mutableState.value = ClientHistoryQueryState.Idle
    }

    /**
     * 保存載入狀態後送出要求，失敗時撤回配對。
     *
     * @param requestId 此次唯一配對鍵。
     * @param kind 此次要求期待的回應種類。
     * @param send 實際線路傳送。
     * @return 此次要求的配對識別碼。
     */
    private fun begin(requestId: String, kind: HistoryQueryKind, send: () -> Unit): String {
        if (kind != HistoryQueryKind.ROUND_EVENTS) pendingRoundEvents = null
        if (kind != HistoryQueryKind.ROUND_STATE) pendingRoundState = null
        correlation.begin(requestId, kind)
        mutableState.value = ClientHistoryQueryState.Loading(requestId)
        try {
            send()
        } catch (exception: RuntimeException) {
            logger.warn("History query could not be sent: requestId={}, kind={}", requestId, kind, exception)
            correlation.cancel(requestId)
            pendingRoundEvents = null
            pendingRoundState = null
            mutableState.value = ClientHistoryQueryState.SendFailed(requestId)
        }
        return requestId
    }
}

/**
 * 單局事件要求與回應共同的目標，用來核對回應是否屬於目前的要求。
 *
 * @property matchId 對局識別碼。
 * @property roundNumber 局序號。
 * @property startTransactionIndex 事件頁的起始交易索引。
 */
private data class RoundEventsTarget(val matchId: String, val roundNumber: Int, val startTransactionIndex: Int) {
    companion object {
        /** 取得要求的目標。 */
        fun of(request: HistoryRoundEventsRequestDto) = RoundEventsTarget(request.matchId, request.roundNumber, request.startTransactionIndex)

        /** 取得回應的目標。 */
        fun of(response: HistoryRoundEventsResponseDto) = RoundEventsTarget(response.matchId, response.roundNumber, response.startTransactionIndex)

        /** 取得被丟棄回應的目標。任何一個欄位讀不出來時為 null。 */
        fun of(reply: RejectedReply): RoundEventsTarget? = RoundEventsTarget(
            matchId = reply.field(name = "matchId", deserializer = String.serializer()) ?: return null,
            roundNumber = reply.field(name = "roundNumber", deserializer = Int.serializer()) ?: return null,
            startTransactionIndex = reply.field(name = "startTransactionIndex", deserializer = Int.serializer()) ?: return null,
        )
    }
}

/**
 * 單局桌況要求與回應共同的目標，用來核對回應是否屬於目前的要求。
 *
 * @property matchId 對局識別碼。
 * @property roundNumber 局序號。
 * @property position 局內位置。
 */
private data class RoundStateTarget(val matchId: String, val roundNumber: Int, val position: HistoryRoundPositionDto) {
    companion object {
        /** 取得要求的目標。 */
        fun of(request: HistoryRoundStateRequestDto) = RoundStateTarget(request.matchId, request.roundNumber, request.position)

        /** 取得回應的目標。 */
        fun of(response: HistoryRoundStateResponseDto) = RoundStateTarget(response.matchId, response.roundNumber, response.position)

        /** 取得被丟棄回應的目標。任何一個欄位讀不出來時為 null。 */
        fun of(reply: RejectedReply): RoundStateTarget? = RoundStateTarget(
            matchId = reply.field(name = "matchId", deserializer = String.serializer()) ?: return null,
            roundNumber = reply.field(name = "roundNumber", deserializer = Int.serializer()) ?: return null,
            position = reply.field(name = "position", deserializer = HistoryRoundPositionDto.serializer()) ?: return null,
        )
    }
}
