package com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryGenerationReceipt
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryArchiveRecord
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryGapTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryMatchTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryParticipantResultTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryParticipantTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryPendingEventTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryRecordingStopTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryReplayPayloadCodec
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryReplayPayloadRead
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryReplayTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryResultProjectionTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryRoundTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryTerminalRecord
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryTerminalTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryTombstoneTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryStore
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.maintenance.isTombstoned
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.maintenance.measureDiskUsage
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.query.HISTORY_REPLAY_QUERY_BYTES
import org.jetbrains.exposed.v1.core.VarCharColumnType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

/**
 * 已記錄終局時間的場次 ID，不讀取其他欄位。
 *
 * @return 場次 ID。
 */
internal fun SqliteHistoryStore.readTerminalIds(): Set<String> = leasedTransaction {
    HistoryTerminalTable.select(HistoryTerminalTable.matchId).mapTo(mutableSetOf()) { it[HistoryTerminalTable.matchId] }
}

/**
 * 讀取指定場次已保存的終點。
 *
 * @param matchIds 場次 ID。
 * @return 依場次 ID 分組的終點；沒有終點的場次不在結果中。
 */
internal fun SqliteHistoryStore.readTerminals(matchIds: Collection<String>): Map<String, List<HistoryTerminalRecord>> {
    if (matchIds.isEmpty()) return emptyMap()
    return leasedTransaction {
        HistoryTerminalTable.selectAll().where { HistoryTerminalTable.matchId inList matchIds }
            .map { row ->
                HistoryTerminalRecord(
                    matchId = row[HistoryTerminalTable.matchId],
                    tableId = row[HistoryTerminalTable.tableId],
                    endedAtEpochMillis = row[HistoryTerminalTable.endedAtEpochMillis],
                    completed = row[HistoryTerminalTable.completed],
                )
            }
            .groupBy { it.matchId }
    }
}

/**
 * 已封存場次 ID。用於略過其原始事件的缺口推導。
 *
 * @return 已有 Replay 的對局 ID 集合。
 */
internal fun SqliteHistoryStore.readReplayIds(): Set<String> = leasedTransaction {
    HistoryReplayTable.select(HistoryReplayTable.matchId).mapTo(mutableSetOf()) { it[HistoryReplayTable.matchId] }
}

/**
 * 讀取並解壓單場 Replay。先在資料庫端檢查存放大小，不把超大內容載入 Kotlin 記憶體，解壓在交易結束後進行。
 *
 * - 上限指解壓後的 UTF-8 位元組數。gzip 存放大小不會明顯大於原文，存放大小超過同一上限時直接視為過大。
 * - 無法還原的內容（例如以未壓縮文字存下的牌譜）只讓該場 Replay 無法讀取並記錄警告。
 *   資料列不刪除，其他場次不受影響，也不會自動轉換。
 *
 * @param matchId 欲讀取的對局識別碼。
 * @param maximumBytes 允許載入與解析的解壓後 UTF-8 位元組上限。
 * @return 缺少、超過大小限制、無法還原，或受限的 Replay JSON。
 */
internal fun SqliteHistoryStore.readReplayPayload(matchId: String, maximumBytes: Int): HistoryReplayPayloadRead {
    require(matchId.isNotBlank()) { "History match ID must not be blank" }
    require(maximumBytes > 0) { "History replay size limit must be positive" }
    var stored = ByteArray(0)
    val rejected = leasedTransaction {
        val storedBytes = TransactionManager.current().exec(
            stmt = "SELECT length(CAST(payload AS BLOB)) FROM history_replay WHERE match_id = ?",
            args = listOf(VarCharColumnType() to matchId),
        ) { result ->
            if (result.next()) result.getLong(1) else null
        } ?: return@leasedTransaction HistoryReplayPayloadRead.Missing
        if (storedBytes > maximumBytes.toLong()) return@leasedTransaction HistoryReplayPayloadRead.TooLarge
        stored = HistoryReplayTable.select(HistoryReplayTable.payload)
            .where { HistoryReplayTable.matchId eq matchId }
            .single()[HistoryReplayTable.payload]
        null
    }
    if (rejected != null) return rejected
    val read = HistoryReplayPayloadCodec.decompress(stored, maximumBytes)
    if (read is HistoryReplayPayloadRead.Unreadable) {
        logger.warn("History replay payload for match {} cannot be restored", matchId, read.cause)
    }
    return read
}

/**
 * 讀取單場保存狀態所需的最小 SQL 證據，不載入 Replay payload。
 *
 * @param matchId 欲查詢的對局識別碼。
 * @return 單一交易內取得的保存證據。
 */
internal fun SqliteHistoryStore.readArchiveStatusEvidence(matchId: String): HistoryArchiveStatusEvidence = leasedTransaction {
    val replay = HistoryReplayTable.select(HistoryReplayTable.matchId).where { HistoryReplayTable.matchId eq matchId }.any()
    val tombstone = HistoryTombstoneTable.selectAll().where { HistoryTombstoneTable.matchId eq matchId }.any()
    val pending = HistoryPendingEventTable.select(HistoryPendingEventTable.matchId).where { HistoryPendingEventTable.matchId eq matchId }.any()
    val failed = HistoryGapTable.selectAll().where { HistoryGapTable.matchId eq matchId }.any() ||
        HistoryRecordingStopTable.selectAll().where { HistoryRecordingStopTable.matchId eq matchId }.any() ||
        HistoryTerminalTable.selectAll().where {
            (HistoryTerminalTable.matchId eq matchId) and (HistoryTerminalTable.completed eq false)
        }.any()
    val participants = HistoryParticipantTable.select(HistoryParticipantTable.playerId)
        .where { HistoryParticipantTable.matchId eq matchId }
        .mapTo(mutableSetOf()) { it[HistoryParticipantTable.playerId] }
    HistoryArchiveStatusEvidence(replay, tombstone, pending, failed, participants)
}

/**
 * 查詢至多一百個生成場次的封存及清理證據，不反序列化 Replay。
 *
 * @param matchIds 此批工作建立的場次 ID。
 * @return 仍存在的 Replay 存放位元組數（壓縮後）、已清理 ID、資料庫記下不會封存的 ID 及目前磁碟大小。
 */
internal fun SqliteHistoryStore.readGenerationReceipt(matchIds: Set<String>): HistoryGenerationReceipt {
    require(matchIds.size <= 100) { "History generation receipt is limited to 100 matches" }
    val sizes = mutableMapOf<String, Long>()
    val pruned = mutableSetOf<String>()
    val unarchivable = mutableSetOf<String>()
    if (matchIds.isNotEmpty()) {
        leasedTransaction {
            val placeholders = matchIds.joinToString(",") { "?" }
            val arguments = matchIds.map { VarCharColumnType() to it }
            TransactionManager.current().exec("SELECT match_id, length(CAST(payload AS BLOB)) FROM history_replay WHERE match_id IN ($placeholders)", arguments) { rows ->
                while (rows.next()) sizes[rows.getString(1)] = rows.getLong(2)
            }
            TransactionManager.current().exec("SELECT match_id FROM history_tombstone WHERE match_id IN ($placeholders)", arguments) { rows ->
                while (rows.next()) pruned += rows.getString(1)
            }
            val failed = "SELECT match_id FROM history_gap WHERE match_id IN ($placeholders) " +
                "UNION SELECT match_id FROM history_recording_stop WHERE match_id IN ($placeholders) " +
                "UNION SELECT match_id FROM history_terminal WHERE completed = 0 AND match_id IN ($placeholders)"
            TransactionManager.current().exec(failed, arguments + arguments + arguments) { rows ->
                while (rows.next()) unarchivable += rows.getString(1)
            }
        }
    }
    return HistoryGenerationReceipt(sizes, pruned, unarchivable, measureDiskUsage())
}

/**
 * 在同一筆 SQLite 交易中寫入摘要與 Replay，並移除原始待寫事件。
 *
 * - 已記錄停止診斷的場次拒絕封存；有已知序號缺口時不建立新封存。
 *
 * - Replay 以 [HistoryReplayPayloadCodec] 壓縮後存放，壓縮在交易開始前完成。
 * - 同場已有 Replay 時比對解壓後的文字，不比對壓縮後的位元組。
 * - 既有內容無法還原，或解壓後超過 [HISTORY_REPLAY_QUERY_BYTES] 時，視為內容衝突。
 *
 * @param record 已驗證完整的封存資料。
 * @return 新封存成功時為 `true`。已清理或相同 Replay 已存在時為 `false`。
 */
internal fun SqliteHistoryStore.archive(record: HistoryArchiveRecord): Boolean {
    val compressedReplay = HistoryReplayPayloadCodec.compress(record.replayPayload)
    return leasedTransaction { archiveInTransaction(record, compressedReplay) }
}

/**
 * 在呼叫端的 SQLite 交易中寫入封存資料。
 *
 * @param record 已驗證完整的封存資料。
 * @param compressedReplay [HistoryArchiveRecord.replayPayload] 的存放位元組。
 * @return 新封存成功時為 `true`。已清理或相同 Replay 已存在時為 `false`。
 */
private fun SqliteHistoryStore.archiveInTransaction(record: HistoryArchiveRecord, compressedReplay: ByteArray): Boolean {
    if (isTombstoned(record.matchId)) return false
    check(
        HistoryRecordingStopTable.selectAll().where { HistoryRecordingStopTable.matchId eq record.matchId }.empty(),
    ) { "History replay cannot be archived after recording stopped" }
    val existing = HistoryReplayTable.selectAll().where { HistoryReplayTable.matchId eq record.matchId }.singleOrNull()
    if (existing != null) {
        val restored = HistoryReplayPayloadCodec.decompress(existing[HistoryReplayTable.payload], HISTORY_REPLAY_QUERY_BYTES)
        check(restored == HistoryReplayPayloadRead.Found(record.replayPayload)) { "History replay identity conflicts with existing content" }
        return false
    }
    check(HistoryGapTable.selectAll().where { HistoryGapTable.matchId eq record.matchId }.empty()) {
        "History replay cannot be archived with a known sequence gap"
    }
    HistoryReplayTable.insert {
        it[matchId] = record.matchId
        it[formatVersion] = 1
        it[createdAtEpochMillis] = record.endedAtEpochMillis
        it[payload] = compressedReplay
    }
    HistoryMatchTable.insert {
        it[matchId] = record.matchId
        it[tableId] = record.tableId
        it[ruleId] = record.ruleId
        it[dimensionId] = record.dimensionId
        it[status] = "COMPLETED"
        it[startedAtEpochMillis] = record.startedAtEpochMillis
        it[endedAtEpochMillis] = record.endedAtEpochMillis
    }
    record.participants.forEach { participant ->
        HistoryParticipantTable.insert {
            it[matchId] = record.matchId
            it[seatIndex] = participant.seatIndex
            it[playerId] = participant.playerId
            it[aiStrategyId] = participant.aiStrategyId
            it[characterAppearance] = participant.characterAppearance
        }
    }
    HistoryResultProjectionTable.insert {
        it[matchId] = record.matchId
        it[durationMillis] = (record.endedAtEpochMillis - record.startedAtEpochMillis).takeIf { duration -> duration >= 0L }
    }
    record.participantResults.forEach { result ->
        HistoryParticipantResultTable.insert {
            it[matchId] = record.matchId
            it[seatIndex] = result.seatIndex
            it[finalScore] = result.finalScore
            it[finalRank] = result.finalRank
        }
    }
    record.rounds.forEach { round ->
        HistoryRoundTable.insert {
            it[matchId] = record.matchId
            it[roundNumber] = round.roundNumber
            it[startedAtEpochMillis] = round.startedAtEpochMillis
            it[endedAtEpochMillis] = round.endedAtEpochMillis
        }
    }
    HistoryPendingEventTable.deleteWhere { HistoryPendingEventTable.matchId eq record.matchId }
    return true
}

/**
 * 寫入終局摘要。已清理場次的延遲訊息會被安全忽略。
 *
 * @param terminals 權威狀態移除交易產生的終端摘要。
 */
internal fun SqliteHistoryStore.recordTerminals(terminals: List<HistoryTerminalRecord>) {
    if (terminals.isEmpty()) return
    terminals.forEach {
        require(it.matchId.isNotBlank()) { "History match ID must not be blank" }
        require(it.tableId.isNotBlank()) { "History table ID must not be blank" }
    }
    leasedTransaction {
        terminals.forEach { terminal ->
            if (isTombstoned(terminal.matchId)) return@forEach
            HistoryTerminalTable.insertIgnore {
                it[matchId] = terminal.matchId
                it[tableId] = terminal.tableId
                it[endedAtEpochMillis] = terminal.endedAtEpochMillis
                it[completed] = terminal.completed
            }
            val existing = HistoryTerminalTable.selectAll().where {
                (HistoryTerminalTable.matchId eq terminal.matchId) and
                    (HistoryTerminalTable.tableId eq terminal.tableId)
            }.single()
            check(
                existing[HistoryTerminalTable.endedAtEpochMillis] == terminal.endedAtEpochMillis &&
                    existing[HistoryTerminalTable.completed] == terminal.completed,
            ) { "History terminal identity conflicts with existing content" }
        }
    }
}

/**
 * 讀取清理墓碑，供啟動時過濾延遲 outbox 訊息。
 *
 * @return 已清理對局的穩定 ID 集合。
 */
internal fun SqliteHistoryStore.readTombstones(): Set<String> = leasedTransaction {
    HistoryTombstoneTable.selectAll().mapTo(mutableSetOf()) { it[HistoryTombstoneTable.matchId] }
}

/**
 * 讀取已有終止證據及部分紀錄診斷的 ID，不載入事件或 Replay payload。
 *
 * @return 已由 SQL 保存、可精確確認權威 metadata 的部分場次。
 */
internal fun SqliteHistoryStore.readTerminalPartialIds(): Set<String> = leasedTransaction {
    val diagnosed = HistoryGapTable.select(HistoryGapTable.matchId).mapTo(mutableSetOf()) { it[HistoryGapTable.matchId] } +
        HistoryRecordingStopTable.select(HistoryRecordingStopTable.matchId).map { it[HistoryRecordingStopTable.matchId] }
    HistoryTerminalTable.select(HistoryTerminalTable.matchId, HistoryTerminalTable.completed)
        .filter { !it[HistoryTerminalTable.completed] || it[HistoryTerminalTable.matchId] in diagnosed }
        .mapTo(mutableSetOf()) { it[HistoryTerminalTable.matchId] }
}
