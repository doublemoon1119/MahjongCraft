package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.async.coroutines.awaitAsList
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqlStatement
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.readRows

/**
 * 以結束時間與對局 ID 執行有界 keyset 分頁，不載入未回傳的摘要列。
 *
 * @param limit 單頁筆數，會限制在 1 至 100。
 * @param cursor 上一頁最後一列的排序游標。
 * @param excludedMatchIds 應在 SQL 限制與分頁前排除的對局 ID。
 * @return 完整或已確認部分場次的摘要頁。
 */
internal suspend fun SqliteHistoryStore.readSummaryPage(
    limit: Int = 20,
    cursor: HistorySummaryCursor? = null,
    excludedMatchIds: Set<String> = emptySet(),
): HistorySummaryPage = leasedTransaction {
    val statement = historySummaryPageStatement(limit, cursor, excludedMatchIds)
    val boundedLimit = limit.coerceIn(1, 100)
    val rows = driver.readRows(statement) { row ->
        HistoryStoredMatchSummary(
            matchId = checkNotNull(row.getString(0)),
            state = HistoryStoredMatchState.valueOf(checkNotNull(row.getString(1))),
            startedAtEpochMillis = row.getLong(2),
            endedAtEpochMillis = checkNotNull(row.getLong(3)),
            ruleId = row.getString(4),
            tableId = row.getString(5),
            dimensionId = row.getString(6),
        )
    }
    val hasNext = rows.size > boundedLimit
    val entries = rows.take(boundedLimit)
    HistorySummaryPage(
        entries = entries,
        nextCursor = if (hasNext) {
            entries.lastOrNull()?.let {
                HistorySummaryCursor(it.endedAtEpochMillis, it.matchId)
            }
        } else {
            null
        },
    )
}

/**
 * 依已驗證的 Flow 查詢要求讀取安全摘要，不解碼 Replay 內容。
 *
 * 往前取一頁時以相反順序查詢再反轉，回傳的列一律依顯示順序排列。另以相同篩選條件計算總列數。
 * 游標那一側已經沒有符合的列、但仍有其他符合的列時（例如翻頁途中舊牌譜被清理），往後翻改回最後一頁，往前翻改回第一頁。
 *
 * @param query 已完成權限驗證、範圍限制與游標驗證的查詢。
 * @return 有界 keyset 摘要頁。
 */
suspend fun SqliteHistoryStore.readHistoryQueryPage(query: SqliteHistoryQuery): SqliteHistoryQueryPage = leasedTransaction {
    readHistoryQueryPageInTransaction(query)
}

/**
 * 在目前交易中讀取 [readHistoryQueryPage] 的一頁；游標一側已沒有符合的列時，在同一交易中改讀最接近的有效頁。
 *
 * @param query 已完成權限驗證、範圍限制與游標驗證的查詢。
 * @return 有界 keyset 摘要頁。
 */
private suspend fun HistoryTransaction.readHistoryQueryPageInTransaction(query: SqliteHistoryQuery): SqliteHistoryQueryPage {
    val statements = HistoryListStatements(query)
    val backward = statements.backward
    val totalCount = countMatching(statements.count())
    val rows = driver.readRows(statements.page()) { row ->
        SqliteHistoryQueryEntry(
            matchId = checkNotNull(row.getString(0)),
            tableId = checkNotNull(row.getString(1)),
            state = if (row.getString(11) == "COMPLETE") HistoryStoredMatchState.COMPLETED else HistoryStoredMatchState.PARTIAL,
            outcome = SqliteHistoryMatchOutcome.valueOf(checkNotNull(row.getString(12))),
            startedAtEpochMillis = row.getLong(3),
            endedAtEpochMillis = row.getLong(6),
            ruleId = row.getString(5),
            durationMillis = row.getLong(8),
            participants = emptyList(),
            ownFinalScore = row.getLong(10)?.toStoredInt(),
            ownFinalRank = row.getLong(9)?.toStoredInt(),
            rounds = emptyList(),
        )
    }.map { entry ->
        val rounds = database.historyRoundQueries.selectForMatch(entry.matchId).awaitAsList().map {
            HistoryQueryRound(
                roundNumber = it.round_number.toStoredInt(),
                startedAtEpochMillis = it.started_at_epoch_millis,
                endedAtEpochMillis = it.ended_at_epoch_millis,
            )
        }
        entry.copy(participants = queryParticipants(entry.matchId), rounds = rounds)
    }
    val entries = if (backward) rows.asReversed().toList() else rows
    if (entries.isEmpty() && query.cursor != null && totalCount > 0) {
        // 游標一側的列都已被清理時，改回最接近的有效頁：往後翻改回最後一頁，往前翻改回第一頁。
        val nearest = if (backward) SqliteHistoryPageDirection.AFTER else SqliteHistoryPageDirection.BEFORE
        return readHistoryQueryPageInTransaction(query.copy(cursor = null, direction = nearest))
    }

    /**
     * 取得一列在排序中的位置。
     *
     * @param entry 本頁的一列。
     * @return 可從這一列往前或往後接續的游標。
     */
    fun positionOf(entry: SqliteHistoryQueryEntry): SqliteHistoryCursor {
        val sortValue = when (query.sortField) {
            SqliteHistorySortField.ENDED_AT -> entry.endedAtEpochMillis
            SqliteHistorySortField.DURATION -> entry.durationMillis
            SqliteHistorySortField.OWN_RANK -> entry.ownFinalRank?.toLong()
            SqliteHistorySortField.OWN_SCORE -> entry.ownFinalScore?.toLong()
        }
        return SqliteHistoryCursor(sortValue, entry.matchId, sortValue == null)
    }
    val firstEntryIndex = when {
        entries.isEmpty() -> 0
        query.cursor == null -> if (backward) totalCount - entries.size + 1 else 1
        else -> countMatching(statements.count(statements.cursorPredicate(positionOf(entries.first()), before = true))) + 1
    }
    // 兩側是否還有資料只看本頁在排序中的位置：前面有列才有上一頁，後面有列才有下一頁，不看翻頁的方向。
    val hasEntriesBefore = entries.isNotEmpty() && firstEntryIndex > 1
    val hasEntriesAfter = entries.isNotEmpty() && firstEntryIndex + entries.size - 1 < totalCount
    return SqliteHistoryQueryPage(
        entries = entries,
        firstEntryIndex = firstEntryIndex,
        nextCursor = if (hasEntriesAfter) positionOf(entries.last()) else null,
        previousCursor = if (hasEntriesBefore) positionOf(entries.first()) else null,
        totalCount = totalCount,
    )
}

/**
 * 只讀已授權歷史內容涉及場次的角色描述，供平台回覆附帶外觀。
 *
 * 呼叫端必須先通過同場歷史查詢。此方法不是公開 UUID／場次探查入口。
 *
 * @param matchId 已授權的封存場次。
 * @return 最多四位參與者的固定外觀保存文字。
 */
internal suspend fun SqliteHistoryStore.readCharacterAppearances(matchId: String): Map<String, String> = leasedTransaction {
    database.historyParticipantQueries
        .characterAppearancesForMatch(maximumBytes = MAX_CHARACTER_APPEARANCE_BYTES.toLong(), matchId = matchId)
        .awaitAsList()
        .mapNotNull { row -> row.appearance?.let { row.player_id to it } }
        .toMap()
}

/**
 * 在目前交易中讀取單一對局的參與者摘要。
 *
 * @param matchId 已通過查詢範圍與公開條件的對局 ID。
 * @return 依開局座位排序的參與者及可證實結果。
 */
private suspend fun HistoryTransaction.queryParticipants(matchId: String): List<HistoryQueryParticipant> = database.historyParticipantQueries.withResultsForMatch(matchId).awaitAsList().map {
    HistoryQueryParticipant(
        seatIndex = it.seat_index.toStoredInt(),
        playerId = it.player_id,
        aiStrategyId = it.ai_strategy_id,
        finalScore = it.final_score?.toStoredInt(),
        finalRank = it.final_rank?.toStoredInt(),
    )
}

/**
 * 在目前交易中計算一個 COUNT 查詢。
 *
 * @param statement [HistoryListStatements.count] 的查詢。
 * @return 筆數。
 */
private suspend fun HistoryTransaction.countMatching(statement: SqlStatement): Int = driver.readRows(statement) { row ->
    checkNotNull(row.getLong(0)).toStoredInt()
}.single()
