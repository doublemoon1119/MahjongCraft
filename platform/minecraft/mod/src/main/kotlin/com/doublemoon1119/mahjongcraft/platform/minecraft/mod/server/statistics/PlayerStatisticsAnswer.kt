package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryLimits
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDto
import kotlin.uuid.Uuid

/**
 * 查詢一位玩家的對局數據並組成回覆。
 *
 * @param store 對局數據的儲存。沒有接上資料庫時為 null。
 * @param evaluator 提供規則登記的統計項目。
 * @param playerId 連線的玩家。
 * @param request 玩家的要求。
 * @param importInProgress 是否正在補算過去的對局。
 * @return 對局數據，或不含對局數據的錯誤回覆。
 */
internal suspend fun answerPlayerStatistics(
    store: MatchStatisticsStore?,
    evaluator: PlayerStatisticsItemEvaluator,
    playerId: Uuid,
    request: PlayerStatisticsRequestDto,
    importInProgress: Boolean,
): PlayerStatisticsResponseDto {
    val requestedRule = request.ruleModuleId
    val validRule = requestedRule == null || requestedRule.isNotBlank() && requestedRule.length <= HistoryQueryLimits.MAX_RULE_ID_LENGTH
    val recentMatchLimit = request.recentMatchLimit
    if (!validRule || recentMatchLimit != null && recentMatchLimit !in 1..MAX_RECENT_MATCH_LIMIT) return failedPlayerStatistics(request, HistoryQueryErrorCodeDto.INVALID_REQUEST)
    if (store == null) return failedPlayerStatistics(request, HistoryQueryErrorCodeDto.NOT_AVAILABLE)
    val played = store.readPlayedRuleModuleIds(playerId)
    val ruleModuleId = requestedRule ?: played.firstOrNull()
    val statistics = ruleModuleId?.let { store.readStatistics(playerId, PlayerStatisticsQuery(ruleModuleId = it, humans = request.humans.toDomain(), recentMatchLimit = recentMatchLimit)) }
    return PlayerStatisticsResponseDto(
        requestId = request.requestId,
        errorCode = null,
        playedRuleModuleIds = played,
        ruleModuleId = ruleModuleId,
        statistics = statistics?.toDto(evaluator.kindsOf(ruleModuleId)),
        importInProgress = importInProgress,
    )
}

/**
 * 組成不含對局數據的錯誤回覆。
 *
 * @param request 玩家的要求。
 * @param errorCode 失敗原因。
 * @return 錯誤回覆。
 */
internal fun failedPlayerStatistics(request: PlayerStatisticsRequestDto, errorCode: HistoryQueryErrorCodeDto): PlayerStatisticsResponseDto = PlayerStatisticsResponseDto(
    requestId = request.requestId,
    errorCode = errorCode,
    playedRuleModuleIds = emptyList(),
    ruleModuleId = null,
    statistics = null,
    importInProgress = false,
)

/** 要求可以指定的最近對局數上限。 */
private const val MAX_RECENT_MATCH_LIMIT = 1000
