package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayerRowDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingResponseDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseFailure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryQuerySettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryRequestGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryRequestPriority
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.toBrowseFailure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 送出對局數據的要求並等待配對的回覆：查詢、公開與分享、釘選徽章，以及尋找其他玩家。
 *
 * - 一次只有一筆要求在途，兩次要求之間等滿伺服器公布的間隔。伺服器的對局數據名額與牌譜查詢分開計算，因此不必等牌譜的查詢。
 * - 要求只屬於提出當時的連線。等待送出途中切換連線時不送到新的伺服器。
 * - 只在用戶端主執行緒呼叫。
 *
 * @property sender 實際傳送要求的邊界。
 * @property now 取得當下真實時間的單調時間來源，見 [ClientHistoryRequestGate]。
 */
internal class ClientPlayerStatisticsQuery(
    private val sender: PlayerStatisticsSender,
    val now: () -> Duration,
) {
    /** 記錄要求送不出去的 logger。 */
    private val logger = mahjongCraftLogger(ClientPlayerStatisticsQuery::class)

    /** 目前連線的伺服器公布的間隔。 */
    val settings: ClientHistoryQuerySettings = ClientHistoryQuerySettings()

    /** 目前連線的版本，切換連線時遞增。 */
    private var sessionRevision = 0L

    /** 要求的送出順序與間隔。 */
    private val gate = ClientHistoryRequestGate(minimumInterval = { settings.minimumInterval.value }, now = now, sessionRevision = { sessionRevision })

    /** 等待回覆的查詢。 */
    private val statistics = Exchange<PlayerStatisticsPayload>()

    /** 等待回覆的公開與分享要求。 */
    private val sharing = Exchange<StatisticsSharingDto>()

    /** 等待回覆的釘選要求。 */
    private val badgePins = Exchange<List<String>>()

    /** 等待回覆的玩家清單。 */
    private val players = Exchange<List<StatisticsPlayerRowDto>>()

    /**
     * 等到可以送出時，以當時的條件查詢一位玩家的對局數據。
     *
     * @param playerId 玩家。null 時查詢自己。
     * @param conditions 取得送出當下的條件。
     * @return 送出的條件與結果。
     */
    suspend fun query(playerId: Uuid?, conditions: () -> PlayerStatisticsConditions): Pair<PlayerStatisticsConditions, PlayerStatisticsResult<PlayerStatisticsPayload>> = statistics.request(conditions) { requestId, sent -> sender.send(PlayerStatisticsRequestDto(requestId = requestId, playerId = playerId?.toString(), conditions = sent.toDto())) }

    /**
     * 改變自己的公開與分享狀態。
     *
     * @param action 要做的動作。
     * @param conditions 分享的條件。
     * @return 動作之後的狀態。
     */
    suspend fun changeSharing(action: StatisticsSharingActionDto, conditions: PlayerStatisticsConditions): PlayerStatisticsResult<StatisticsSharingDto> = sharing.request({ conditions }) { requestId, sent -> sender.send(StatisticsSharingRequestDto(requestId = requestId, action = action, conditions = sent.toDto())) }.second

    /**
     * 等到可以送出時，以當時的內容取代自己釘選的徽章。
     *
     * @param pinnedIds 取得送出當下釘選的進度識別碼，依顯示順序排列。
     * @return 送出的內容與保存的結果。
     */
    suspend fun pinBadges(pinnedIds: () -> List<String>): Pair<List<String>, PlayerStatisticsResult<List<String>>> = badgePins.request(pinnedIds) { requestId, sent -> sender.send(StatisticsBadgePinsRequest(requestId = requestId, pinnedIds = sent)) }

    /**
     * 等到可以送出時，以當時的文字尋找其他玩家。
     *
     * @param nameQuery 取得送出當下的名稱片段。
     * @return 送出的文字與結果。
     */
    suspend fun findPlayers(nameQuery: () -> String): Pair<String, PlayerStatisticsResult<List<StatisticsPlayerRowDto>>> = players.request(nameQuery) { requestId, sent -> sender.send(StatisticsPlayersRequestDto(requestId = requestId, nameQuery = sent)) }

    /**
     * 套用對局數據的回覆。不是目前要求的回覆略過，其他種類的回覆也相同。
     *
     * @param payload 已解碼的回覆與徽章。
     */
    fun apply(payload: PlayerStatisticsPayload) = statistics.complete(payload.response.requestId, payload.response.errorCode, payload)

    /**
     * 套用公開與分享的回覆。
     *
     * @param response 已解碼的回覆。
     */
    fun apply(response: StatisticsSharingResponseDto) = sharing.complete(response.requestId, response.errorCode, response.sharing)

    /**
     * 套用釘選徽章的回覆。
     *
     * @param response 已解碼的回覆。
     */
    fun apply(response: StatisticsBadgePinsResponse) = badgePins.complete(response.requestId, response.errorCode, response.pinnedIds)

    /**
     * 套用玩家清單的回覆。
     *
     * @param response 已解碼的回覆。
     */
    fun apply(response: StatisticsPlayersResponseDto) = players.complete(response.requestId, response.errorCode, response.players)

    /** 連線切換時結束等待中的要求，並恢復預設的間隔。 */
    fun clear() {
        sessionRevision++
        settings.reset()
        statistics.disconnect()
        sharing.disconnect()
        badgePins.disconnect()
        players.disconnect()
    }

    /**
     * 一種要求與它的回覆。
     *
     * @param T 成功時的回覆。
     */
    private inner class Exchange<T : Any> {
        /** 等待回覆的識別碼與結果。沒有時為 null。 */
        private var pending: Pair<String, CompletableDeferred<PlayerStatisticsResult<T>>>? = null

        /**
         * 等到可以送出時送出要求，並等待回覆。
         *
         * @param C 要求的內容。
         * @param content 取得送出當下的內容。
         * @param send 以配對識別碼與內容送出要求。
         * @return 送出的內容與結果。
         */
        suspend fun <C> request(content: () -> C, send: (String, C) -> Unit): Pair<C, PlayerStatisticsResult<T>> {
            val revision = sessionRevision
            val slot = gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)
            val sent = content()
            val current = Uuid.random().toString() to CompletableDeferred<PlayerStatisticsResult<T>>()
            pending = current
            try {
                if (revision != sessionRevision) return sent to PlayerStatisticsResult.Failed(HistoryBrowseFailure.DISCONNECTED)
                if (!trySend { send(current.first, sent) }) return sent to PlayerStatisticsResult.Failed(HistoryBrowseFailure.SEND_FAILED)
                return sent to (withTimeoutOrNull(HistoryBrowseTiming.responseTimeout) { current.second.await() } ?: PlayerStatisticsResult.Failed(HistoryBrowseFailure.CLIENT_TIMEOUT))
            } finally {
                if (pending === current) pending = null
                slot.settle()
            }
        }

        /**
         * 套用回覆。
         *
         * @param requestId 配對識別碼。
         * @param errorCode 錯誤碼。成功時為 null。
         * @param response 成功時的內容。
         */
        fun complete(requestId: String, errorCode: HistoryQueryErrorCodeDto?, response: T?) {
            val result = pending?.takeIf { it.first == requestId }?.second ?: return
            result.complete(
                value = when {
                    errorCode != null -> PlayerStatisticsResult.Failed(errorCode.toBrowseFailure())
                    response == null -> PlayerStatisticsResult.Failed(HistoryBrowseFailure.UNREADABLE_RESPONSE)
                    else -> PlayerStatisticsResult.Loaded(response)
                },
            )
        }

        /** 結束等待中的要求。 */
        fun disconnect() {
            pending?.second?.complete(PlayerStatisticsResult.Failed(HistoryBrowseFailure.DISCONNECTED))
        }
    }

    /**
     * 送出一筆要求。
     *
     * @param send 送出的動作。
     * @return 連線無法傳送時為 false。
     */
    private fun trySend(send: () -> Unit): Boolean = try {
        send()
        true
    } catch (failure: IllegalStateException) {
        logger.warn("Match data request could not be sent", failure)
        false
    }
}
