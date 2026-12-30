package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryLimits
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.ReplayStatisticsProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsParticipant
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.parseBoundedReplayJson
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 由已經打完、牌譜完整的對局補算還沒列入的對局數據。例如世界在有對局數據之前就保存了牌譜，或對局開始時無法記錄對局數據。
 *
 * - 從最近結束的對局開始，一場一場讀取與計算；已經列入的對局不重讀，中斷後再次呼叫會接著補算。
 * - 只有讀取資料庫內容時佔用牌譜資料庫，解析與計算在這之外進行；資料庫忙碌時等一段時間再試。
 * - 無法讀取的牌譜、規則已經移除的對局與沒有保存最終名次的對局直接略過。
 *
 * @param statistics 對局數據的儲存。
 * @param evaluator 計算登記的統計項目。
 * @param moduleRegistry 取得對局的規則模組，用來依規則的牌序排列手牌。
 * @param pause 每場之間的停頓，讓補算不持續佔用處理器與資料庫。
 * @param retryDelay 牌譜資料庫忙碌時重試的間隔。
 * @return 全部牌譜都處理完時為 true。牌譜資料庫無法使用或存檔已經關閉時為 false，下次可以再次呼叫。
 */
@MahjongCraftPlatformApi
suspend fun HistoryOutboxWriter.importMatchStatistics(
    statistics: MatchStatisticsStore,
    evaluator: PlayerStatisticsItemEvaluator,
    moduleRegistry: MahjongModuleRegistry,
    pause: Duration = 100.milliseconds,
    retryDelay: Duration = 1.seconds,
): Boolean {
    val sessionId = currentSessionId ?: return false
    var cursor: SqliteHistoryCursor? = null
    do {
        val page = whenAvailable(retryDelay) { completedMatches(cursor, sessionId) } ?: return false
        page.entries.filter { match -> match.participants.any { it.aiStrategyId == null } }.forEach { match ->
            if (statistics.isCounted(Uuid.parse(match.matchId))) return@forEach
            val payload = whenAvailable(retryDelay) { replayPayload(match.matchId, sessionId) } ?: return false
            if (payload is HistoryReplayPayloadRead.Found) calculateStatistics(match, payload.payload, evaluator, moduleRegistry)?.let { statistics.importCompleted(listOf(it)) }
            delay(pause)
        }
        cursor = page.nextCursor
    } while (cursor != null)
    return true
}

/**
 * 執行一次管理讀取，資料庫忙碌時等到可用為止。
 *
 * @param T 讀取的內容。
 * @param retryDelay 忙碌時重試的間隔。
 * @param read 管理讀取。
 * @return 讀取的內容。資料庫無法使用或 session 已經結束時為 null。
 */
private suspend fun <T : Any> whenAvailable(retryDelay: Duration, read: suspend () -> HistoryManagementResult<T>): T? {
    while (true) {
        when (val result = read()) {
            is HistoryManagementResult.Success -> return result.value
            is HistoryManagementResult.Busy -> delay(retryDelay)
            is HistoryManagementResult.Disconnected, is HistoryManagementResult.Failed, HistoryManagementResult.SessionChanged -> return null
        }
    }
}

/**
 * 讀取一頁已經打完、牌譜完整的對局，最近結束的在前。不含仍可接續的對局。
 *
 * @param cursor 上一頁的 [SqliteHistoryQueryPage.nextCursor]。null 時從最近結束的對局開始。
 * @param sessionId 呼叫端捕捉的存檔 session。
 * @return 對局摘要分頁，或受管理邊界限制的失敗結果。
 */
private suspend fun HistoryOutboxWriter.completedMatches(cursor: SqliteHistoryCursor?, sessionId: Uuid): HistoryManagementResult<SqliteHistoryQueryPage> {
    val excluded = store.snapshot().continuableMatchIds()
    return manage(sessionId) { activeDatabase, _ ->
        activeDatabase.readHistoryQueryPage(
            query = SqliteHistoryQuery(
                playerId = null,
                includeAll = true,
                sortField = SqliteHistorySortField.ENDED_AT,
                sortDirection = SqliteHistorySortDirection.DESC,
                outcome = SqliteHistoryOutcomeFilter.NORMAL_COMPLETED,
                integrityFilter = SqliteHistoryIntegrityFilter.COMPLETE,
                pageSize = HistoryQueryLimits.MAX_PAGE_SIZE,
                cursor = cursor,
                excludedMatchIds = excluded,
            ),
        )
    }
}

/**
 * 讀取一場牌譜存放的內容。
 *
 * @param matchId 對局識別碼。
 * @param sessionId 呼叫端捕捉的存檔 session。
 * @return 牌譜內容，或受管理邊界限制的失敗結果。
 */
private suspend fun HistoryOutboxWriter.replayPayload(matchId: String, sessionId: Uuid): HistoryManagementResult<HistoryReplayPayloadRead> = manage(sessionId) { activeDatabase, _ ->
    activeDatabase.readReplayPayload(matchId, HISTORY_REPLAY_QUERY_BYTES)
}

/**
 * 由一場打完的牌譜計算每位真人玩家的對局數據。
 *
 * @param match 對局摘要。
 * @param payload 牌譜 JSON。
 * @param evaluator 計算登記的統計項目。
 * @param moduleRegistry 取得對局的規則模組。
 * @return 對局數據。牌譜或規則設定無法讀取，或沒有保存最終名次時為 null。
 */
private suspend fun HistoryOutboxWriter.calculateStatistics(
    match: SqliteHistoryQueryEntry,
    payload: String,
    evaluator: PlayerStatisticsItemEvaluator,
    moduleRegistry: MahjongModuleRegistry,
): CompletedMatchStatistics? {
    val ranks = match.participants.associate { Uuid.parse(it.playerId) to (it.finalRank ?: return null) }
    val scores = match.participants.associate { Uuid.parse(it.playerId) to (it.finalScore ?: return null) }
    val matchId = Uuid.parse(match.matchId)
    val ruleModuleId = match.ruleId ?: return null
    val endedAtEpochMillis = match.endedAtEpochMillis ?: return null
    val document = (parseBoundedReplayJson(payload) as? ReplayReadResult.Success)?.value ?: return null
    val ruleConfig = ruleConfig(document, matchId) ?: return null
    val projector = ReplayStatisticsProjector(
        ruleModuleId = ruleModuleId,
        ruleConfig = ruleConfig,
        tileOrder = moduleRegistry.getModule(ruleConfig).tileOrder,
        evaluator = evaluator,
    )
    val read = CompactReplayRoundReader(replayRegistries.componentViews).readMatchFacts(document, matchId, projector::visit)
    val players = (read as? ReplayReadResult.Success)?.value?.players ?: return null
    return projector.calculate(
        matchId = matchId,
        endedAtEpochMillis = endedAtEpochMillis,
        players = players,
        participants = match.participants.map { StatisticsParticipant(playerId = Uuid.parse(it.playerId), isAi = it.aiStrategyId != null) },
        finalRanksByPlayerId = ranks,
        finalScoresByPlayerId = scores,
    )
}

/**
 * 還原牌譜保存的規則設定。
 *
 * @param document 已解析的牌譜。
 * @param matchId 對局識別碼。
 * @return 規則設定。提供這個規則的擴充已經移除，或設定損毀時為 null。
 */
private fun HistoryOutboxWriter.ruleConfig(document: JsonObject, matchId: Uuid): MahjongRuleConfig? = try {
    CompactReplayCodec.decodeRuleSettings(document, replayRegistries, matchId).ruleConfig
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}
