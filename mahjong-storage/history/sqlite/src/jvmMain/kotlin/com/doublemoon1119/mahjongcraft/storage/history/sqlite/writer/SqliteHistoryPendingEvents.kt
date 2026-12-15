package com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryGapTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryPendingEventTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryRecordingStopTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryReplayTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryTombstoneTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.PendingSequenceSummary
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryStore
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive.firstMissingSequence
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.maintenance.isTombstoned
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.core.min
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/**
 * 同鍵、同內容重送視為成功。同鍵、不同內容拒絕且不覆寫原事件。
 *
 * @param record 待寫入的歷史事件。
 */
fun SqliteHistoryStore.appendPending(record: PendingHistoryRecord) = appendPendingBatch(listOf(record))

/**
 * 同一批事件在單一 SQLite 交易內處理。已清理場次的事件直接略過；其餘事件與既有同鍵事件內容不同時，整批回滾。
 *
 * @param records 待寫入的歷史事件批次。
 */
internal fun SqliteHistoryStore.appendPendingBatch(records: List<PendingHistoryRecord>) {
    records.forEach { record ->
        require(record.matchId.isNotBlank()) { "History match ID must not be blank" }
        require(record.sequence > 0L) { "History event sequence must be positive" }
        require(record.payloadVersion > 0) { "History payload version must be positive" }
    }
    if (records.isEmpty()) return
    leasedTransaction {
        records.forEach { record -> appendPendingInTransaction(record) }
    }
}

/**
 * 在呼叫端的 SQLite 交易中插入或核對單筆事件。
 *
 * @param record 待寫入的歷史事件。
 */
private fun SqliteHistoryStore.appendPendingInTransaction(record: PendingHistoryRecord) {
    if (isTombstoned(record.matchId)) return
    HistoryPendingEventTable.insertIgnore {
        it[matchId] = record.matchId
        it[sequence] = record.sequence
        it[roundNumber] = record.roundNumber
        it[occurredAtEpochMillis] = record.occurredAtEpochMillis
        it[payloadVersion] = record.payloadVersion
        it[payload] = record.payload
    }
    val existing = HistoryPendingEventTable.selectAll().where {
        (HistoryPendingEventTable.matchId eq record.matchId) and
            (HistoryPendingEventTable.sequence eq record.sequence)
    }.single()
    check(
        existing[HistoryPendingEventTable.roundNumber] == record.roundNumber &&
            existing[HistoryPendingEventTable.occurredAtEpochMillis] == record.occurredAtEpochMillis &&
            existing[HistoryPendingEventTable.payloadVersion] == record.payloadVersion &&
            existing[HistoryPendingEventTable.payload] == record.payload,
    ) { "History event identity conflicts with existing content" }
}

/**
 * 每場待寫事件的序號彙總。只讀主鍵，不讀取 payload。
 *
 * @return 以場次 ID 索引的彙總。
 */
internal fun SqliteHistoryStore.readPendingSequenceSummaries(): Map<String, PendingSequenceSummary> = leasedTransaction {
    val count = HistoryPendingEventTable.sequence.count()
    val first = HistoryPendingEventTable.sequence.min()
    val last = HistoryPendingEventTable.sequence.max()
    HistoryPendingEventTable.select(HistoryPendingEventTable.matchId, count, first, last)
        .groupBy(HistoryPendingEventTable.matchId)
        .associate { row ->
            row[HistoryPendingEventTable.matchId] to PendingSequenceSummary(
                count = row[count],
                first = checkNotNull(row[first]) { "Pending history group has no first sequence" },
                last = checkNotNull(row[last]) { "Pending history group has no last sequence" },
            )
        }
}

/**
 * 一場待寫事件的序號，依序排列。只讀主鍵，不讀取 payload。
 *
 * @param matchId 場次 ID。
 * @return 由小到大的序號。
 */
internal fun SqliteHistoryStore.readPendingSequences(matchId: String): List<Long> = leasedTransaction {
    HistoryPendingEventTable.select(HistoryPendingEventTable.sequence)
        .where { HistoryPendingEventTable.matchId eq matchId }
        .orderBy(HistoryPendingEventTable.sequence)
        .map { it[HistoryPendingEventTable.sequence] }
}

/**
 * 一場序號大於 [afterSequence] 的待寫事件，依序排列。
 *
 * @param matchId 場次 ID。
 * @param afterSequence 只讀取大於這個序號的事件。
 * @return 由小到大的事件。
 */
internal fun SqliteHistoryStore.readPendingAfter(matchId: String, afterSequence: Long): List<PendingHistoryRecord> = leasedTransaction {
    HistoryPendingEventTable.selectAll()
        .where { (HistoryPendingEventTable.matchId eq matchId) and (HistoryPendingEventTable.sequence greater afterSequence) }
        .orderBy(HistoryPendingEventTable.sequence)
        .map { it.toPendingRecord() }
}

/**
 * 一場指定序號的待寫事件，依序排列。資料庫沒有的序號不出現在結果中。
 *
 * @param matchId 場次 ID。
 * @param sequences 要讀取的序號。
 * @return 由小到大的事件。
 */
internal fun SqliteHistoryStore.readPendingAt(matchId: String, sequences: Collection<Long>): List<PendingHistoryRecord> = leasedTransaction {
    if (sequences.isEmpty()) return@leasedTransaction emptyList()
    HistoryPendingEventTable.selectAll()
        .where { (HistoryPendingEventTable.matchId eq matchId) and (HistoryPendingEventTable.sequence inList sequences) }
        .orderBy(HistoryPendingEventTable.sequence)
        .map { it.toPendingRecord() }
}

/**
 * 按權威序號讀取指定場次的原始暫存事件。
 *
 * @param matchId 對局穩定識別碼。
 * @return 依事件序號排序的暫存事件。
 */
internal fun SqliteHistoryStore.readPending(matchId: String): List<PendingHistoryRecord> = leasedTransaction {
    HistoryPendingEventTable.selectAll().where { HistoryPendingEventTable.matchId eq matchId }
        .orderBy(HistoryPendingEventTable.sequence)
        .map { it.toPendingRecord() }
}

/**
 * 讀取所有未封存事件，供啟動時與權威 outbox 對帳。
 *
 * @return 依場次及序號排序的待寫事件。
 */
internal fun SqliteHistoryStore.readAllPending(): List<PendingHistoryRecord> = leasedTransaction {
    HistoryPendingEventTable.selectAll()
        .orderBy(HistoryPendingEventTable.matchId to SortOrder.ASC, HistoryPendingEventTable.sequence to SortOrder.ASC)
        .map { it.toPendingRecord() }
}

/**
 * 讀取已確認缺口，不以無內容事件填補。
 *
 * @return 對局 ID 與最早缺少序號的對照。
 */
internal fun SqliteHistoryStore.readGaps(): Map<String, Long> = leasedTransaction {
    HistoryGapTable.selectAll().associate { it[HistoryGapTable.matchId] to it[HistoryGapTable.firstMissingSequence] }
}

/**
 * 保留每場最早缺口。重複對帳不會將缺口推後。
 *
 * @param gaps 對局 ID 與最早缺失序號的對照。
 */
internal fun SqliteHistoryStore.recordGaps(gaps: Map<String, Long>) {
    if (gaps.isEmpty()) return
    leasedTransaction {
        gaps.forEach { (matchId, sequence) ->
            if (isTombstoned(matchId)) return@forEach
            require(sequence > 0L) { "Missing history sequence must be positive" }
            HistoryGapTable.insertIgnore {
                it[HistoryGapTable.matchId] = matchId
                it[firstMissingSequence] = sequence
            }
            val existing = HistoryGapTable.selectAll().where { HistoryGapTable.matchId eq matchId }
                .single()[HistoryGapTable.firstMissingSequence]
            HistoryGapTable.update({ HistoryGapTable.matchId eq matchId }) {
                it[firstMissingSequence] = minOf(existing, sequence)
            }
        }
    }
}

/**
 * 保存設定停止診斷。相同原因重送視為成功，不覆寫不同原因。
 *
 * @param stops 對局 UUID 字串與穩定停止原因的對照。
 */
internal fun SqliteHistoryStore.recordRecordingStops(stops: Map<String, String>) {
    if (stops.isEmpty()) return
    leasedTransaction {
        stops.forEach { (matchId, reason) ->
            if (isTombstoned(matchId)) return@forEach
            require(matchId.isNotBlank()) { "History match ID must not be blank" }
            require(reason.isNotBlank()) { "History recording stop reason must not be blank" }
            HistoryRecordingStopTable.insertIgnore {
                it[HistoryRecordingStopTable.matchId] = matchId
                it[HistoryRecordingStopTable.reason] = reason
            }
            val existing = HistoryRecordingStopTable.selectAll()
                .where { HistoryRecordingStopTable.matchId eq matchId }
                .single()[HistoryRecordingStopTable.reason]
            check(existing == reason) { "History recording stop reason conflicts with existing content" }
        }
    }
}

/**
 * 讀取設定停止診斷，供完整封存防護及記錄狀態確認。
 *
 * @return 對局 UUID 字串與穩定停止原因的對照。
 */
internal fun SqliteHistoryStore.readRecordingStops(): Map<String, String> = leasedTransaction {
    HistoryRecordingStopTable.selectAll().associate {
        it[HistoryRecordingStopTable.matchId] to it[HistoryRecordingStopTable.reason]
    }
}

/**
 * 在同一次交易中分類一批待寫候選場次：哪些已清理、哪些已有 Replay。只查給定的場次；沒有場次時不開交易。
 *
 * @param matchIds 候選場次 ID。
 * @return 分類。
 */
internal fun SqliteHistoryStore.classifyPendingMatches(matchIds: Collection<String>): HistoryPendingClassification {
    if (matchIds.isEmpty()) return HistoryPendingClassification(tombstoned = emptySet(), archived = emptySet())
    return leasedTransaction {
        HistoryPendingClassification(
            tombstoned = HistoryTombstoneTable.select(HistoryTombstoneTable.matchId)
                .where { HistoryTombstoneTable.matchId inList matchIds }
                .mapTo(mutableSetOf()) { it[HistoryTombstoneTable.matchId] },
            archived = HistoryReplayTable.select(HistoryReplayTable.matchId)
                .where { HistoryReplayTable.matchId inList matchIds }
                .mapTo(mutableSetOf()) { it[HistoryReplayTable.matchId] },
        )
    }
}
