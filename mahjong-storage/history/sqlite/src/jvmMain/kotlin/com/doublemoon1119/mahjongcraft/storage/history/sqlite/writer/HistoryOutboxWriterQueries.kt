package com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryListRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryAccess
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryScope
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistorySummaryRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundEvents
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryArchiveStatus
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayJsonParseLimits
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.parseBoundedReplayJson
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryReplayPayloadRead
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive.readArchiveStatusEvidence
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive.readReplayPayload
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive.toStatus
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.HistoryReplayDocumentRead
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.HistorySummaryCursor
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.HistorySummaryPage
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.SqliteHistoryQueryPage
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.authorizedHistoryReplay
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.readAuthorizedHistoryRound
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.readCharacterAppearances
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.readHistoryQueryPage
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.readSummaryPage
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.toSqliteQuery
import kotlin.uuid.Uuid

/**
 * 查詢伺服器內部摘要，不授予一般玩家查閱權限。
 *
 * @param limit 每頁 1～100 筆，預設 20。
 * @param cursor 上一頁的穩定游標。
 * @param expectedSessionId 原要求所屬 session。
 * @return 不含活動場次與牌面內容的摘要分頁。
 */
internal suspend fun HistoryOutboxWriter.summaries(
    limit: Int = 20,
    cursor: HistorySummaryCursor? = null,
    expectedSessionId: Uuid? = currentSessionId,
): HistoryManagementResult<HistorySummaryPage> = manage(expectedSessionId) { activeDatabase, _ ->
    val snapshot = store.snapshot()
    val active = snapshot.games.values.mapTo(mutableSetOf()) { it.matchId.toString() } +
        snapshot.historyRecordingState.transfersByMatchId.keys.map { it.toString() }
    activeDatabase.readSummaryPage(limit, cursor, active)
}

/**
 * 於唯一資料庫 session 內讀取經授權的玩家歷史清單。
 *
 * @param access 由連線提供的可信身分。
 * @param request 已通過 Flow 驗證的要求。
 * @param sessionId 收到要求時捕捉的世界 session。
 * @param participantIds 名稱篩選解析出的玩家 UUID。null 表示不限制名稱。
 * @return 同一政策 lease 下的有界資料庫結果。
 */
suspend fun HistoryOutboxWriter.queryList(
    access: HistoryQueryAccess,
    request: HistoryListRequest,
    sessionId: Uuid?,
    participantIds: Set<String>? = null,
): HistoryManagementResult<SqliteHistoryQueryPage> = manage(sessionId) { activeDatabase, _ ->
    activeDatabase.readHistoryQueryPage(request.toSqliteQuery(access, excludedHistoryMatches(), participantIds))
}

/**
 * 於唯一資料庫 session 內讀取經授權的單場摘要。
 *
 * @param access 由連線提供的可信身分。
 * @param request 已通過 Flow 驗證的要求。
 * @param sessionId 收到要求時捕捉的世界 session。
 * @return 不存在、未公開或未授權皆為空頁，不揭露原因差異。
 */
suspend fun HistoryOutboxWriter.querySummary(
    access: HistoryQueryAccess,
    request: HistorySummaryRequest,
    sessionId: Uuid?,
): HistoryManagementResult<SqliteHistoryQueryPage> = manage(sessionId) { activeDatabase, _ ->
    activeDatabase.readHistoryQueryPage(
        query = HistoryListRequest(scope = request.scope, pageSize = 1)
            .toSqliteQuery(access, excludedHistoryMatches()).copy(matchId = request.matchId.toString()),
    )
}

/**
 * 用同一歷史查詢條件重驗場次，取得平台自己編碼的固定角色描述，不解碼。
 *
 * @param access 可信連線身分。
 * @param request 已驗證摘要要求。
 * @param sessionId 收到要求時的保存 session。
 * @return 依玩家 ID 排列的已編碼外觀。未授權、未公開或外觀缺失時為空，不影響正常歷史內容。
 */
suspend fun HistoryOutboxWriter.encodedCharacterAppearances(
    access: HistoryQueryAccess,
    request: HistorySummaryRequest,
    sessionId: Uuid?,
): HistoryManagementResult<Map<String, String>> = manage(sessionId) { activeDatabase, _ ->
    val query = HistoryListRequest(scope = request.scope, pageSize = 1).toSqliteQuery(access, excludedHistoryMatches()).copy(matchId = request.matchId.toString())
    if (activeDatabase.readHistoryQueryPage(query).entries.none { it.matchId == request.matchId.toString() }) return@manage emptyMap()
    activeDatabase.readCharacterAppearances(request.matchId.toString())
}

/**
 * 讀取一場已封存的牌譜文件，不解碼內容。
 *
 * @param matchId 欲讀取的對局識別碼。
 * @param maximumBytes 允許載入與解析的牌譜解壓後 UTF-8 位元組上限。
 * @param sessionId 呼叫端捕捉的存檔 session。
 * @return 牌譜文件或讀不到的原因，或受管理邊界限制的失敗結果。
 */
@MahjongCraftPlatformApi
suspend fun HistoryOutboxWriter.replayDocument(
    matchId: Uuid,
    maximumBytes: Int,
    sessionId: Uuid,
): HistoryManagementResult<HistoryReplayDocumentRead> = manage(sessionId) { activeDatabase, _ ->
    when (val read = activeDatabase.readReplayPayload(matchId.toString(), maximumBytes)) {
        HistoryReplayPayloadRead.Missing -> HistoryReplayDocumentRead.Missing
        HistoryReplayPayloadRead.TooLarge -> HistoryReplayDocumentRead.TooLarge
        is HistoryReplayPayloadRead.Unreadable -> HistoryReplayDocumentRead.Unreadable
        is HistoryReplayPayloadRead.Found -> when (val parsed = parseBoundedReplayJson(read.payload, ReplayJsonParseLimits(maximumUtf8Bytes = maximumBytes))) {
            is ReplayReadResult.Success -> HistoryReplayDocumentRead.Found(parsed.value)
            else -> HistoryReplayDocumentRead.Unparseable
        }
    }
}

/**
 * 在正式資料庫 session 內解碼 Replay header 的開局設定。
 *
 * @param matchId 欲讀取的對局識別碼。
 * @param maximumBytes 允許載入與解析的 Replay 解壓後 UTF-8 位元組上限。
 * @param sessionId 收到要求時捕捉的世界 session。
 * @return 開局時保存的遊戲設定，或受管理邊界限制的失敗結果。
 */
suspend fun HistoryOutboxWriter.readRuleSettings(
    matchId: Uuid,
    maximumBytes: Int,
    sessionId: Uuid?,
): HistoryManagementResult<GameConfig> = manage(sessionId) { activeDatabase, _ ->
    when (val read = activeDatabase.readReplayPayload(matchId.toString(), maximumBytes)) {
        HistoryReplayPayloadRead.Missing -> throw IllegalStateException("History replay is not available")
        HistoryReplayPayloadRead.TooLarge -> throw IllegalStateException("History replay exceeds the query size limit")
        is HistoryReplayPayloadRead.Unreadable -> throw IllegalStateException("History replay cannot be restored")
        is HistoryReplayPayloadRead.Found -> {
            val parsed = parseBoundedReplayJson(read.payload, ReplayJsonParseLimits(maximumUtf8Bytes = maximumBytes))
            val document = (parsed as? ReplayReadResult.Success)?.value
                ?: error("History replay cannot be parsed within query limits")
            CompactReplayCodec.decodeRuleSettings(document, replayRegistries, matchId)
        }
    }
}

/**
 * 在唯一 session 與政策 lease 內讀取一頁已授權交易。
 *
 * @param access 可信連線身分。
 * @param matchId 對局識別碼。
 * @param queryScope 要求範圍。
 * @param roundNumber 保存局序號。
 * @param startIndex 起始交易索引。
 * @param limit 最多交易筆數。
 * @param sessionId 收到要求時的世界 session。
 * @return 有界事件頁或安全錯誤。
 */
suspend fun HistoryOutboxWriter.queryRoundEvents(
    access: HistoryQueryAccess,
    matchId: Uuid,
    queryScope: HistoryQueryScope,
    roundNumber: Int,
    startIndex: Int,
    limit: Int,
    sessionId: Uuid?,
): HistoryManagementResult<HistoryQueryResult<HistoryRoundEvents>> = manage(sessionId) { activeDatabase, _ ->
    readAuthorizedHistoryRound(
        database = activeDatabase, access = access, policy = historyQueryPolicy(), matchId = matchId, scope = queryScope, excluded = excludedHistoryMatches(),
        parse = { parseBoundedReplayJson(it) },
        read = { CompactReplayRoundReader(replayRegistries.componentViews).readEvents(it, matchId, roundNumber, startIndex, limit) },
        identity = { it.identity },
    )
}

/**
 * 在唯一 session 與政策 lease 內，一次走過重建已授權的連續交易位置。
 *
 * @param access 可信連線身分。
 * @param matchId 對局識別碼。
 * @param queryScope 要求範圍。
 * @param roundNumber 保存局序號。
 * @param position 第一個位置：初始桌況或指定交易後。
 * @param count 最多幾個連續位置。
 * @param sessionId 收到要求時的世界 session。
 * @return 依位置先後排列的完整狀態或安全錯誤。
 */
suspend fun HistoryOutboxWriter.queryRoundStates(
    access: HistoryQueryAccess,
    matchId: Uuid,
    queryScope: HistoryQueryScope,
    roundNumber: Int,
    position: HistoryRoundPosition,
    count: Int,
    sessionId: Uuid?,
): HistoryManagementResult<HistoryQueryResult<List<HistoryRoundState>>> = manage(sessionId) { activeDatabase, _ ->
    readAuthorizedHistoryRound(
        database = activeDatabase, access = access, policy = historyQueryPolicy(), matchId = matchId, scope = queryScope, excluded = excludedHistoryMatches(),
        parse = { parseBoundedReplayJson(it) },
        read = { CompactReplayRoundReader(replayRegistries.componentViews).readStates(it, matchId, roundNumber, position, count) },
        identity = { it.first().identity },
    )
}

/**
 * 在回覆前重新確認場次仍可公開，不再次讀取 Replay。
 *
 * @param access 目前可信身分。
 * @param matchId 原要求對局。
 * @param queryScope 原要求範圍。
 * @param sessionId 原世界 session。
 * @return 確認結果，不攜帶歷史內容。
 */
suspend fun HistoryOutboxWriter.confirmRoundPublication(
    access: HistoryQueryAccess,
    matchId: Uuid,
    queryScope: HistoryQueryScope,
    sessionId: Uuid?,
): HistoryManagementResult<HistoryQueryResult<Unit>> = manage(sessionId) { activeDatabase, _ ->
    when (val result = authorizedHistoryReplay(activeDatabase, access, historyQueryPolicy(), matchId, queryScope, excludedHistoryMatches())) {
        is HistoryQueryResult.Failure -> result
        is HistoryQueryResult.Success -> HistoryQueryResult.Success(Unit)
    }
}

/**
 * 取得目前有效查詢政策，不沿用要求開始時的設定。
 *
 * @return 記錄政策以外的獨立查詢政策。
 */
private fun HistoryOutboxWriter.historyQueryPolicy(): HistoryQueryPolicy = settings().query

/**
 * 依權威記錄狀態與 SQLite 證據判定單場歷史保存狀態。
 *
 * @param access 可信查詢身分。管理員只在目前政策允許時可查詢未參與場次。
 * @param matchId 欲查詢的對局識別碼。
 * @param sessionId 收到要求時捕捉的世界 session。
 * @return 不包含 Replay 內容或資料庫內部診斷的穩定狀態。
 */
suspend fun HistoryOutboxWriter.archiveStatus(
    access: HistoryQueryAccess,
    matchId: Uuid,
    sessionId: Uuid?,
): HistoryManagementResult<HistoryArchiveStatus> = manage(sessionId) { activeDatabase, _ ->
    val id = matchId.toString()
    val snapshot = store.snapshot()
    val recording = snapshot.historyRecordingState
    val evidence = activeDatabase.readArchiveStatusEvidence(id)
    val queryPolicy = settings().query
    val activeGame = snapshot.games.values.firstOrNull { it.matchId == matchId }
    val ended = recording.endedMatches[matchId]
    val activeParticipant = activeGame?.tableState?.players?.any { it.id == access.principalId } == true
    val endedParticipant = access.principalId in (ended?.participantIds ?: emptySet())
    val authorized = access.isAdministrator &&
        queryPolicy.allowAdministratorQuery ||
        access.principalId.toString() in evidence.participantIds ||
        activeParticipant ||
        endedParticipant
    val pendingOutbox = recording.pendingEvents.any { it.matchId == matchId } ||
        matchId in recording.transfersByMatchId ||
        activeGame != null &&
        recording.decisionsByMatchId[matchId] == HistoryRecordingDecision.RECORDING
    evidence.toStatus(
        decision = recording.decisionsByMatchId[matchId] ?: ended?.decision,
        pendingOutbox = pendingOutbox,
        queryEnabled = queryPolicy.queryEnabled,
        authorized = authorized,
        active = activeGame != null || matchId in recording.transfersByMatchId,
    )
}

/**
 * 取得目前仍能接續的對局，不因暫時缺少資料庫列而公開。
 *
 * @return 正式遊戲及隔離轉移中場次的識別碼。
 */
private suspend fun HistoryOutboxWriter.excludedHistoryMatches(): Set<String> {
    val snapshot = store.snapshot()
    return snapshot.games.values.mapTo(mutableSetOf()) { it.matchId.toString() } +
        snapshot.historyRecordingState.transfersByMatchId.keys.map { it.toString() }
}
