package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCandidate

/**
 * 以 SQLite BLOB 長度計算指定對局的邏輯 payload 大小。
 *
 * @param matchIds 要計算的對局 ID 集合。
 * @return 指定對局的 Replay 存放位元組數（壓縮後），加上暫存事件及角色外觀的 UTF-8 位元組總數。
 */
internal suspend fun SqliteHistoryStore.logicalPayloadBytes(matchIds: Collection<String>): Long = leasedTransaction {
    logicalPayloadBytesInTransaction(matchIds)
}

/**
 * 在目前 SQLite 交易中建立可供保留政策評估的場次候選。
 *
 * @return 目前交易中可供保留政策評估的完整或已確認部分場次。
 */
internal suspend fun HistoryTransaction.retentionCandidatesInTransaction(): List<HistoryRetentionCandidate> {
    val complete = database.historyMatchQueries.selectAll().awaitAsList().mapNotNull { summary ->
        val ended = summary.ended_at_epoch_millis ?: return@mapNotNull null
        if (summary.status != "COMPLETED" || !database.historyReplayQueries.existsForMatch(summary.match_id).awaitAsOne()) {
            return@mapNotNull null
        }
        val bytes = logicalPayloadBytesInTransaction(setOf(summary.match_id))
        HistoryRetentionCandidate(summary.match_id, summary.started_at_epoch_millis, ended, false, bytes)
    }
    val partial = database.historyTerminalQueries.selectAll().awaitAsList().mapNotNull { terminal ->
        val matchId = terminal.match_id
        if (database.historyReplayQueries.existsForMatch(matchId).awaitAsOne()) return@mapNotNull null
        val interrupted = !terminal.completed.toStoredBoolean() ||
            database.historyGapQueries.existsForMatch(matchId).awaitAsOne() ||
            database.historyRecordingStopQueries.existsForMatch(matchId).awaitAsOne()
        if (!interrupted) return@mapNotNull null
        val summary = database.historyMatchQueries.selectForMatch(matchId).awaitAsOneOrNull()
        val ended = terminal.ended_at_epoch_millis
        val started = summary?.started_at_epoch_millis
            ?: database.historyPendingEventQueries.earliestOccurredAt(matchId).awaitAsOne().earliest
            ?: ended
        HistoryRetentionCandidate(
            matchId = matchId,
            startedAtEpochMillis = started,
            endedAtEpochMillis = summary?.ended_at_epoch_millis ?: ended,
            interrupted = interrupted,
            logicalBytes = logicalPayloadBytesInTransaction(setOf(matchId)),
        )
    }
    return (complete + partial).distinctBy { it.matchId }.sortedBy { it.endedAtEpochMillis }
}

/**
 * 在目前 SQLite 交易中計算 payload 的存放位元組數，不載入內容。
 *
 * @param matchIds 要計算的場次，同一 ID 只計一次。
 * @return Replay 壓縮後的存放大小，加上 SQL 暫存事件與角色外觀的 UTF-8 位元組數。
 */
private suspend fun HistoryTransaction.logicalPayloadBytesInTransaction(matchIds: Collection<String>): Long {
    if (matchIds.isEmpty()) return 0L
    var total = 0L
    matchIds.distinct().chunked(PAYLOAD_QUERY_BATCH_SIZE).forEach { batch ->
        total = addExact(total, database.historyReplayQueries.storedBytesIn(batch).awaitAsOne())
        total = addExact(total, database.historyPendingEventQueries.storedBytesIn(batch).awaitAsOne())
        total = addExact(total, database.historyParticipantQueries.storedBytesIn(batch).awaitAsOne())
    }
    return total
}

/** 單次大小查詢的參數數量上限，避免不限場數時超出 SQLite bind 限制。 */
private const val PAYLOAD_QUERY_BATCH_SIZE = 500
