package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ClientRequestIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.HistoryQueryLimits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryAdmissionLimits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryQueryExecution
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.errorCode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.hasNoOtherLiveConnection
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.toKotlinUuid

/**
 * 回覆玩家查詢自己的對局數據。只查詢連線玩家本人，不受牌譜查閱設定影響。
 *
 * @property statistics 這個存檔的對局數據。
 * @property evaluator 提供規則登記的統計項目。
 * @param configState 目前的伺服器設定，查詢頻率與同時進行的上限和牌譜查詢相同，但名額分開計算。
 * @param scope 執行查詢的背景作用域。查詢只讀，關服時直接取消。
 * @param dispatchers 提供回覆時使用的伺服器主執行緒。
 * @property json 線路序列化設定。
 * @property replyGate 建立請求的回覆對象；延後回覆只送給原要求的連線。
 */
class PlayerStatisticsQueryService(
    private val statistics: MatchStatisticsService,
    private val evaluator: PlayerStatisticsItemEvaluator,
    configState: MinecraftServerConfigState,
    scope: SessionBackgroundScope,
    dispatchers: CoroutineDispatchers,
    private val json: NetworkJson,
    private val replyGate: WorldReplyGate,
) {
    /** 不向玩家傳送原始查詢例外的診斷 logger。 */
    private val logger = mahjongCraftLogger(PlayerStatisticsQueryService::class)

    /** 每連線最多一份待執行工作。 */
    private val admission = HistoryQueryAdmission(limits = {
        configState.current.history.let { HistoryQueryAdmissionLimits(it.queryMinimumInterval, it.queryMaxOutstanding, it.queryRejectionReplyInterval) }
    })

    /** 執行查詢與取消清理。 */
    private val execution = HistoryQueryExecution(scope, dispatchers, admission, HistoryQueryLimits.timeout)

    /**
     * 清除離線玩家的查詢名額。
     *
     * @param events 只在清理時收到的伺服器事件登記。
     */
    fun registerEvents(events: ServerEvents) {
        events.onPlayerDisconnect { player -> if (player.hasNoOtherLiveConnection()) admission.remove(player.uuid.toKotlinUuid()) }
    }

    /**
     * 接收一次查詢，在背景讀取後回覆原要求的連線。
     *
     * @param player 已驗證連線玩家。
     * @param request 有界線路要求。
     */
    fun receive(player: ServerPlayer, request: PlayerStatisticsRequestDto) {
        if (!ClientRequestIds.isValid(request.requestId)) return
        val reply = replyGate.replyTo(player)
        execution.launch(
            principalId = reply.playerId,
            onRejected = { rejected -> send(player, failedPlayerStatistics(request, rejected.errorCode())) },
            canStart = { reply.currentPlayer() != null },
            query = { answerPlayerStatistics(statistics.store, evaluator, reply.playerId, request, importInProgress = statistics.isImporting) },
            timeoutResponse = { failedPlayerStatistics(request, HistoryQueryErrorCodeDto.TIMEOUT) },
            failureResponse = { error ->
                logger.error("Player statistics query failed", error)
                failedPlayerStatistics(request, HistoryQueryErrorCodeDto.NOT_AVAILABLE)
            },
            isCurrentSession = { reply.currentPlayer() != null },
            send = { response -> reply.currentPlayer()?.let { send(it, response) } },
        )
    }

    /**
     * 送出回覆。必須在伺服器主執行緒呼叫。
     *
     * @param player 目前的連線玩家。
     * @param response 回覆內容。
     */
    private fun send(player: ServerPlayer, response: PlayerStatisticsResponseDto) {
        MahjongChannels.playerStatisticsResponse.sendTo(player, json, response)
    }
}
