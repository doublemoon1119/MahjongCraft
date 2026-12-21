package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne

/**
 * 同鍵、同內容重送視為成功。同鍵、不同內容拒絕且不覆寫原事件。
 *
 * @param record 待寫入的歷史事件。
 */
suspend fun SqliteHistoryStore.appendPending(record: PendingHistoryRecord) = appendPendingBatch(listOf(record))

/**
 * 同一批事件在單一 SQLite 交易內處理。已清理場次的事件直接略過；其餘事件與既有同鍵事件不是同一事件時，整批回滾。
 *
 * @param records 待寫入的歷史事件批次。
 * @param sameEvent 判斷既有資料列與新資料列是否為同一事件，例如 [PendingHistoryEvents.sameEvent]；預設要求完全相同。
 *   判斷時拋出的例外會讓整批回滾。
 */
internal suspend fun SqliteHistoryStore.appendPendingBatch(
    records: List<PendingHistoryRecord>,
    sameEvent: (PendingHistoryRecord, PendingHistoryRecord) -> Boolean = { stored, incoming -> stored == incoming },
) {
    records.forEach { record ->
        require(record.matchId.isNotBlank()) { "History match ID must not be blank" }
        require(record.sequence > 0L) { "History event sequence must be positive" }
        require(record.payloadVersion > 0) { "History payload version must be positive" }
    }
    if (records.isEmpty()) return
    leasedWriteTransaction {
        records.forEach { record -> appendPendingInTransaction(record, sameEvent) }
    }
}

/**
 * 在呼叫端的 SQLite 交易中插入或核對單筆事件。
 *
 * @param record 待寫入的歷史事件。
 * @param sameEvent 判斷既有資料列與新資料列是否為同一事件。
 */
private suspend fun HistoryTransaction.appendPendingInTransaction(
    record: PendingHistoryRecord,
    sameEvent: (PendingHistoryRecord, PendingHistoryRecord) -> Boolean,
) {
    if (isTombstoned(record.matchId)) return
    val queries = database.historyPendingEventQueries
    queries.insertIgnoringDuplicate(
        match_id = record.matchId,
        sequence = record.sequence,
        round_number = record.roundNumber.toLong(),
        occurred_at_epoch_millis = record.occurredAtEpochMillis,
        payload_version = record.payloadVersion.toLong(),
        payload = record.payload,
    )
    val existing = queries.selectByKey(match_id = record.matchId, sequence = record.sequence).awaitAsOne().toPendingRecord()
    check(sameEvent(existing, record)) { "History event identity conflicts with existing content" }
}

/**
 * 每場待寫事件的序號彙總。只讀主鍵，不讀取 payload。
 *
 * @return 以場次 ID 索引的彙總。
 */
internal suspend fun SqliteHistoryStore.readPendingSequenceSummaries(): Map<String, PendingSequenceSummary> = leasedTransaction {
    database.historyPendingEventQueries.sequenceSummaries().awaitAsList().associate { row ->
        row.match_id to PendingSequenceSummary(count = row.event_count, first = row.first_sequence, last = row.last_sequence)
    }
}

/**
 * 一場待寫事件的序號，依序排列。只讀主鍵，不讀取 payload。
 *
 * @param matchId 場次 ID。
 * @return 由小到大的序號。
 */
internal suspend fun SqliteHistoryStore.readPendingSequences(matchId: String): List<Long> = leasedTransaction {
    database.historyPendingEventQueries.sequencesForMatch(matchId).awaitAsList()
}

/**
 * 一場序號大於 [afterSequence] 的待寫事件，依序排列。
 *
 * @param matchId 場次 ID。
 * @param afterSequence 只讀取大於這個序號的事件。
 * @return 由小到大的事件。
 */
internal suspend fun SqliteHistoryStore.readPendingAfter(matchId: String, afterSequence: Long): List<PendingHistoryRecord> = leasedTransaction {
    database.historyPendingEventQueries.selectAfter(matchId = matchId, afterSequence = afterSequence).awaitAsList().map { it.toPendingRecord() }
}

/**
 * 一場指定序號的待寫事件，依序排列。資料庫沒有的序號不出現在結果中。
 *
 * @param matchId 場次 ID。
 * @param sequences 要讀取的序號。
 * @return 由小到大的事件。
 */
internal suspend fun SqliteHistoryStore.readPendingAt(matchId: String, sequences: Collection<Long>): List<PendingHistoryRecord> = leasedTransaction {
    // SQLite 限制一句語句的參數數量，因此分批讀取。
    sequences.sorted().chunked(SEQUENCES_PER_QUERY).flatMap { chunk ->
        database.historyPendingEventQueries.selectAt(matchId = matchId, sequences = chunk).awaitAsList().map { it.toPendingRecord() }
    }
}

/**
 * 按權威序號讀取指定場次的原始暫存事件。
 *
 * @param matchId 對局穩定識別碼。
 * @return 依事件序號排序的暫存事件。
 */
internal suspend fun SqliteHistoryStore.readPending(matchId: String): List<PendingHistoryRecord> = leasedTransaction {
    database.historyPendingEventQueries.selectForMatch(matchId).awaitAsList().map { it.toPendingRecord() }
}

/**
 * 讀取所有未封存事件，供啟動時與權威 outbox 對帳。
 *
 * @return 依場次及序號排序的待寫事件。
 */
internal suspend fun SqliteHistoryStore.readAllPending(): List<PendingHistoryRecord> = leasedTransaction {
    database.historyPendingEventQueries.selectAll().awaitAsList().map { it.toPendingRecord() }
}

/**
 * 讀取已確認缺口，不以無內容事件填補。
 *
 * @return 對局 ID 與最早缺少序號的對照。
 */
internal suspend fun SqliteHistoryStore.readGaps(): Map<String, Long> = leasedTransaction {
    database.historyGapQueries.selectAll().awaitAsList().associate { it.match_id to it.first_missing_sequence }
}

/**
 * 保留每場最早缺口。重複對帳不會將缺口推後。
 *
 * @param gaps 對局 ID 與最早缺失序號的對照。
 */
internal suspend fun SqliteHistoryStore.recordGaps(gaps: Map<String, Long>) {
    if (gaps.isEmpty()) return
    leasedWriteTransaction {
        gaps.forEach { (matchId, sequence) ->
            if (isTombstoned(matchId)) return@forEach
            require(sequence > 0L) { "Missing history sequence must be positive" }
            val queries = database.historyGapQueries
            queries.insertIgnoringDuplicate(match_id = matchId, first_missing_sequence = sequence)
            val existing = queries.firstMissingSequence(matchId).awaitAsOne()
            queries.updateFirstMissingSequence(firstMissingSequence = minOf(existing, sequence), matchId = matchId)
        }
    }
}

/**
 * 保存設定停止診斷。相同原因重送視為成功，不覆寫不同原因。
 *
 * @param stops 對局 UUID 字串與穩定停止原因的對照。
 */
internal suspend fun SqliteHistoryStore.recordRecordingStops(stops: Map<String, String>) {
    if (stops.isEmpty()) return
    leasedWriteTransaction {
        stops.forEach { (matchId, reason) ->
            if (isTombstoned(matchId)) return@forEach
            require(matchId.isNotBlank()) { "History match ID must not be blank" }
            require(reason.isNotBlank()) { "History recording stop reason must not be blank" }
            val queries = database.historyRecordingStopQueries
            queries.insertIgnoringDuplicate(match_id = matchId, reason = reason)
            val existing = queries.reasonForMatch(matchId).awaitAsOne()
            check(existing == reason) { "History recording stop reason conflicts with existing content" }
        }
    }
}

/**
 * 讀取設定停止診斷，供完整封存防護及記錄狀態確認。
 *
 * @return 對局 UUID 字串與穩定停止原因的對照。
 */
internal suspend fun SqliteHistoryStore.readRecordingStops(): Map<String, String> = leasedTransaction {
    database.historyRecordingStopQueries.selectAll().awaitAsList().associate { it.match_id to it.reason }
}

/**
 * 在同一次交易中分類一批待寫候選場次：哪些已清理、哪些已有 Replay。只查給定的場次；沒有場次時不開交易。
 *
 * @param matchIds 候選場次 ID。
 * @return 分類。
 */
internal suspend fun SqliteHistoryStore.classifyPendingMatches(matchIds: Collection<String>): HistoryPendingClassification {
    if (matchIds.isEmpty()) return HistoryPendingClassification(tombstoned = emptySet(), archived = emptySet())
    return leasedTransaction {
        HistoryPendingClassification(
            tombstoned = database.historyTombstoneQueries.matchIdsIn(matchIds).awaitAsList().toSet(),
            archived = database.historyReplayQueries.matchIdsIn(matchIds).awaitAsList().toSet(),
        )
    }
}

/** 一次查詢最多指定的序號數。 */
private const val SEQUENCES_PER_QUERY: Int = 500
