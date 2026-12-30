package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseFailure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryQuerySettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryRequestGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.ClientHistoryRequestPriority
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.toBrowseFailure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 送出對局數據查詢並等待配對的回覆。
 *
 * - 一次只有一筆查詢在途，兩次查詢之間等滿伺服器公布的間隔。伺服器的對局數據查詢名額與牌譜查詢分開計算，因此不必等牌譜的查詢。
 * - 只在用戶端主執行緒呼叫。
 *
 * @property sender 實際傳送要求的邊界。
 * @param settings 目前連線的伺服器公布的查詢間隔。
 * @param now 取得當下真實時間的單調時間來源，見 [ClientHistoryRequestGate]。
 */
internal class ClientPlayerStatisticsQuery(
    private val sender: PlayerStatisticsSender,
    settings: ClientHistoryQuerySettings,
    now: () -> Duration,
) {
    /** 記錄查詢送不出去的 logger。 */
    private val logger = mahjongCraftLogger(ClientPlayerStatisticsQuery::class)

    /** 目前連線的版本，切換連線時遞增。 */
    private var sessionRevision = 0L

    /** 對局數據查詢的送出順序與間隔。 */
    private val gate = ClientHistoryRequestGate(minimumInterval = { settings.minimumInterval.value }, now = now, sessionRevision = { sessionRevision })

    /** 等待回覆的查詢。沒有時為 null。 */
    private var pending: Pending? = null

    /**
     * 等到可以送出時，以當時的條件查詢自己的對局數據。
     *
     * @param conditions 取得送出當下的條件。
     * @return 送出的條件與結果。
     */
    suspend fun query(conditions: () -> PlayerStatisticsConditions): Pair<PlayerStatisticsConditions, PlayerStatisticsResult> {
        val slot = gate.awaitSendSlot(ClientHistoryRequestPriority.FOREGROUND)
        val sent = conditions()
        val current = Pending(Uuid.random().toString(), CompletableDeferred())
        pending = current
        val request = PlayerStatisticsRequestDto(
            requestId = current.requestId,
            ruleModuleId = sent.ruleModuleId,
            humans = sent.humans,
            recentMatchLimit = if (sent.recentOnly) PlayerStatisticsConditions.RECENT_MATCH_LIMIT else null,
        )
        try {
            if (!send(request)) return sent to PlayerStatisticsResult.Failed(HistoryBrowseFailure.SEND_FAILED)
            return sent to (withTimeoutOrNull(HistoryBrowseTiming.responseTimeout) { current.result.await() } ?: PlayerStatisticsResult.Failed(HistoryBrowseFailure.CLIENT_TIMEOUT))
        } finally {
            if (pending === current) pending = null
            slot.settle()
        }
    }

    /**
     * 送出查詢。
     *
     * @param request 查詢要求。
     * @return 連線無法傳送時為 false。
     */
    private fun send(request: PlayerStatisticsRequestDto): Boolean = try {
        sender.send(request)
        true
    } catch (failure: IllegalStateException) {
        logger.warn("Match data query could not be sent", failure)
        false
    }

    /**
     * 套用伺服器回覆。不是目前查詢的回覆略過。
     *
     * @param response 已解碼的回覆。
     */
    fun apply(response: PlayerStatisticsResponseDto) {
        val current = pending?.takeIf { it.requestId == response.requestId } ?: return
        current.result.complete(response.errorCode?.let { PlayerStatisticsResult.Failed(it.toBrowseFailure()) } ?: PlayerStatisticsResult.Loaded(response))
    }

    /** 連線切換時結束等待中的查詢。 */
    fun clear() {
        sessionRevision++
        pending?.result?.complete(PlayerStatisticsResult.Failed(HistoryBrowseFailure.DISCONNECTED))
    }

    /**
     * 等待回覆的查詢。
     *
     * @property requestId 配對識別碼。
     * @property result 收到的結果。
     */
    private class Pending(val requestId: String, val result: CompletableDeferred<PlayerStatisticsResult>)
}
