package com.doublemoon1119.mahjongcraft.storage.history.sqlite.maintenance

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCandidate
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryGapTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryMatchTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryPendingEventTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryRecordingStopTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryReplayTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryTerminalTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryStore
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.HistoryStoredMatchSummary
import org.jetbrains.exposed.v1.core.VarCharColumnType
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import java.sql.ResultSet

/**
 * 以 SQLite BLOB 長度計算指定對局的邏輯 payload 大小。
 *
 * @param matchIds 要計算的對局 ID 集合。
 * @return 指定對局的 Replay 存放位元組數（壓縮後），加上暫存事件及角色外觀的 UTF-8 位元組總數。
 */
internal fun SqliteHistoryStore.logicalPayloadBytes(matchIds: Collection<String>): Long = leasedTransaction {
    logicalPayloadBytesInTransaction(matchIds)
}

/**
 * 在目前 SQLite 交易中建立可供保留政策評估的場次候選。
 *
 * @return 目前交易中可供保留政策評估的完整或已確認部分場次。
 */
internal fun SqliteHistoryStore.retentionCandidatesInTransaction(): List<HistoryRetentionCandidate> {
    val complete = HistoryMatchTable.selectAll().mapNotNull { summary ->
        val matchId = summary[HistoryMatchTable.matchId]
        val ended = summary[HistoryMatchTable.endedAtEpochMillis] ?: return@mapNotNull null
        if (summary[HistoryMatchTable.status] != "COMPLETED" ||
            HistoryReplayTable.select(HistoryReplayTable.matchId).where { HistoryReplayTable.matchId eq matchId }.empty()
        ) {
            return@mapNotNull null
        }
        val bytes = logicalPayloadBytesInTransaction(setOf(matchId))
        HistoryRetentionCandidate(matchId, summary[HistoryMatchTable.startedAtEpochMillis], ended, false, bytes)
    }
    val partial = HistoryTerminalTable.selectAll().mapNotNull { terminal ->
        val matchId = terminal[HistoryTerminalTable.matchId]
        if (HistoryReplayTable.select(HistoryReplayTable.matchId).where { HistoryReplayTable.matchId eq matchId }.any()) return@mapNotNull null
        val interrupted = !terminal[HistoryTerminalTable.completed] ||
            HistoryGapTable.selectAll().where { HistoryGapTable.matchId eq matchId }.any() ||
            HistoryRecordingStopTable.selectAll().where { HistoryRecordingStopTable.matchId eq matchId }.any()
        if (!interrupted) return@mapNotNull null
        val summary = HistoryMatchTable.selectAll().where { HistoryMatchTable.matchId eq matchId }.singleOrNull()
        val ended = terminal[HistoryTerminalTable.endedAtEpochMillis]
        val started = summary?.get(HistoryMatchTable.startedAtEpochMillis)
            ?: HistoryPendingEventTable.select(HistoryPendingEventTable.occurredAtEpochMillis).where { HistoryPendingEventTable.matchId eq matchId }
                .minOfOrNull { it[HistoryPendingEventTable.occurredAtEpochMillis] }
            ?: ended
        HistoryRetentionCandidate(
            matchId = matchId,
            startedAtEpochMillis = started,
            endedAtEpochMillis = summary?.get(HistoryMatchTable.endedAtEpochMillis) ?: ended,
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
private fun SqliteHistoryStore.logicalPayloadBytesInTransaction(matchIds: Collection<String>): Long {
    if (matchIds.isEmpty()) return 0L
    var total = 0L
    matchIds.distinct().chunked(PAYLOAD_QUERY_BATCH_SIZE).forEach { batch ->
        val ids = batch.joinToString(",") { "?" }
        val arguments = batch.map { VarCharColumnType() to it }
        TransactionManager.current().exec("SELECT COALESCE(SUM(length(CAST(payload AS BLOB))), 0) FROM history_replay WHERE match_id IN ($ids)", arguments) { result ->
            if (result.next()) total = Math.addExact(total, result.getLong(1))
        }
        TransactionManager.current().exec("SELECT COALESCE(SUM(length(CAST(payload AS BLOB))), 0) FROM history_pending_event WHERE match_id IN ($ids)", arguments) { result ->
            if (result.next()) total = Math.addExact(total, result.getLong(1))
        }
        TransactionManager.current().exec("SELECT COALESCE(SUM(length(CAST(character_appearance AS BLOB))), 0) FROM history_participant WHERE match_id IN ($ids)", arguments) { result ->
            if (result.next()) total = Math.addExact(total, result.getLong(1))
        }
    }
    return total
}

/**
 * 將摘要查詢列轉為保存場次摘要模型。
 *
 * @return 保留未知 metadata 的摘要。
 */
internal fun ResultSet.toStoredMatchSummary(): HistoryStoredMatchSummary = HistoryStoredMatchSummary(
    matchId = getString("match_id"),
    state = HistoryStoredMatchState.valueOf(getString("state")),
    startedAtEpochMillis = getLong("started_at_epoch_millis").let { if (wasNull()) null else it },
    endedAtEpochMillis = getLong("ended_at_epoch_millis"),
    ruleId = getString("rule_id"),
    tableId = getString("table_id"),
    dimensionId = getString("dimension_id"),
)

/** 單次大小查詢的參數數量上限，避免不限場數時超出 SQLite bind 限制。 */
private const val PAYLOAD_QUERY_BATCH_SIZE = 500
