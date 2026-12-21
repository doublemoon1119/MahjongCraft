package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryGenerationReceipt

/**
 * 已記錄終局時間的場次 ID，不讀取其他欄位。
 *
 * @return 場次 ID。
 */
internal suspend fun SqliteHistoryStore.readTerminalIds(): Set<String> = leasedTransaction {
    database.historyTerminalQueries.matchIds().awaitAsList().toSet()
}

/**
 * 讀取指定場次已保存的終點。
 *
 * @param matchIds 場次 ID。
 * @return 依場次 ID 分組的終點；沒有終點的場次不在結果中。
 */
internal suspend fun SqliteHistoryStore.readTerminals(matchIds: Collection<String>): Map<String, List<HistoryTerminalRecord>> {
    if (matchIds.isEmpty()) return emptyMap()
    return leasedTransaction {
        database.historyTerminalQueries.selectIn(matchIds).awaitAsList()
            .map { row ->
                HistoryTerminalRecord(
                    matchId = row.match_id,
                    tableId = row.table_id,
                    endedAtEpochMillis = row.ended_at_epoch_millis,
                    completed = row.completed.toStoredBoolean(),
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
internal suspend fun SqliteHistoryStore.readReplayIds(): Set<String> = leasedTransaction {
    database.historyReplayQueries.matchIds().awaitAsList().toSet()
}

/**
 * 讀取並解壓單場 Replay。先在資料庫端檢查存放大小，不把超大內容載入 Kotlin 記憶體，解壓在交易結束後進行。
 *
 * - 上限指解壓後的 UTF-8 位元組數。gzip 存放大小不會明顯大於原文，存放大小超過同一上限時直接視為過大。
 * - 先看 `format_version` 欄：這個版本的程式不認得的存放版本（例如較新的 MahjongCraft 寫出的牌譜）不載入內容，
 *   回報 [HistoryReplayPayloadRead.Unsupported] 並記錄警告。
 * - 無法還原的內容（例如以未壓縮文字存下的牌譜）只讓該場 Replay 無法讀取並記錄警告。
 * - 以上兩種情況的資料列都不刪除、不轉換，其他場次不受影響。
 *
 * @param matchId 欲讀取的對局識別碼。
 * @param maximumBytes 允許載入與解析的解壓後 UTF-8 位元組上限。
 * @return 缺少、存放版本不支援、超過大小限制、無法還原，或受限的 Replay JSON。
 */
internal suspend fun SqliteHistoryStore.readReplayPayload(matchId: String, maximumBytes: Int): HistoryReplayPayloadRead {
    require(matchId.isNotBlank()) { "History match ID must not be blank" }
    require(maximumBytes > 0) { "History replay size limit must be positive" }
    var stored = ByteArray(0)
    var formatVersion = HistoryReplayPayloadCodec.FORMAT_VERSION
    val rejected = leasedTransaction {
        val queries = database.historyReplayQueries
        val size = queries.storedSize(matchId).awaitAsOneOrNull() ?: return@leasedTransaction HistoryReplayPayloadRead.Missing
        formatVersion = size.format_version.toStoredInt()
        if (formatVersion != HistoryReplayPayloadCodec.FORMAT_VERSION) return@leasedTransaction HistoryReplayPayloadRead.Unsupported(formatVersion)
        if (size.stored_bytes > maximumBytes.toLong()) return@leasedTransaction HistoryReplayPayloadRead.TooLarge
        stored = queries.payloadForMatch(matchId).awaitAsOne().payload
        null
    }
    val read = rejected ?: onDispatcher { HistoryReplayPayloadCodec.decode(formatVersion, stored, maximumBytes) }
    when (read) {
        is HistoryReplayPayloadRead.Unreadable -> logger.warn("History replay payload for match $matchId cannot be restored", read.cause)
        is HistoryReplayPayloadRead.Unsupported ->
            logger.warn("History replay for match $matchId uses storage version ${read.formatVersion}, which this MahjongCraft cannot read; the row is kept")
        else -> Unit
    }
    return read
}

/**
 * 讀取單場保存狀態所需的最小 SQL 證據，不載入 Replay payload。
 *
 * @param matchId 欲查詢的對局識別碼。
 * @return 單一交易內取得的保存證據。
 */
internal suspend fun SqliteHistoryStore.readArchiveStatusEvidence(matchId: String): HistoryArchiveStatusEvidence = leasedTransaction {
    val replay = database.historyReplayQueries.existsForMatch(matchId).awaitAsOne()
    val tombstone = isTombstoned(matchId)
    val pending = database.historyPendingEventQueries.existsForMatch(matchId).awaitAsOne()
    val failed = database.historyGapQueries.existsForMatch(matchId).awaitAsOne() ||
        database.historyRecordingStopQueries.existsForMatch(matchId).awaitAsOne() ||
        database.historyTerminalQueries.hasIncomplete(matchId).awaitAsOne()
    val participants = database.historyParticipantQueries.playerIdsForMatch(matchId).awaitAsList().toSet()
    HistoryArchiveStatusEvidence(replay, tombstone, pending, failed, participants)
}

/**
 * 查詢至多一百個生成場次的封存及清理證據，不反序列化 Replay。
 *
 * @param matchIds 此批工作建立的場次 ID。
 * @return 仍存在的 Replay 存放位元組數（壓縮後）、已清理 ID、資料庫記下不會封存的 ID 及目前磁碟大小。
 */
internal suspend fun SqliteHistoryStore.readGenerationReceipt(matchIds: Set<String>): HistoryGenerationReceipt {
    require(matchIds.size <= 100) { "History generation receipt is limited to 100 matches" }
    val sizes = mutableMapOf<String, Long>()
    val pruned = mutableSetOf<String>()
    val unarchivable = mutableSetOf<String>()
    if (matchIds.isNotEmpty()) {
        leasedTransaction {
            database.historyReplayQueries.storedBytesByMatchIn(matchIds).awaitAsList().forEach { sizes[it.match_id] = it.stored_bytes }
            pruned += database.historyTombstoneQueries.matchIdsIn(matchIds).awaitAsList()
            unarchivable += database.historyArchiveStatusQueries.unarchivableMatchIdsIn(matchIds).awaitAsList()
        }
    }
    return HistoryGenerationReceipt(sizes, pruned, unarchivable, measureDiskUsage())
}

/**
 * 在同一筆 SQLite 交易中寫入摘要與 Replay，並移除原始待寫事件。
 *
 * - 已記錄停止診斷的場次拒絕封存；有已知序號缺口時不建立新封存。
 * - Replay 以 [HistoryReplayPayloadCodec] 壓縮後存放，壓縮在交易開始前完成。
 * - 同場已有 Replay 時不寫入任何內容，交易結束後才還原既有內容並比對文字，不比對壓縮後的位元組。
 * - 既有內容無法還原、存放版本不是這個版本的程式讀得懂的版本，或解壓後超過 [HISTORY_REPLAY_QUERY_BYTES] 時，視為內容
 *   衝突，不覆寫既有內容。
 *
 * @param record 已驗證完整的封存資料。
 * @return 新封存成功時為 `true`。已清理或相同 Replay 已存在時為 `false`。
 */
internal suspend fun SqliteHistoryStore.archive(record: HistoryArchiveRecord): Boolean = onDispatcher {
    val compressedReplay = HistoryReplayPayloadCodec.compress(record.replayPayload)
    when (val outcome = leasedWriteTransaction { archiveInTransaction(record, compressedReplay) }) {
        ArchiveOutcome.Archived -> true
        ArchiveOutcome.Tombstoned -> false
        is ArchiveOutcome.Existing -> {
            val restored = HistoryReplayPayloadCodec.decode(outcome.formatVersion, outcome.payload, HISTORY_REPLAY_QUERY_BYTES)
            check(restored == HistoryReplayPayloadRead.Found(record.replayPayload)) { "History replay identity conflicts with existing content" }
            false
        }
    }
}

/**
 * 讀取一場 Replay 的存放位元組，不解壓。
 *
 * @param matchId 場次 ID。
 * @param maximumBytes 允許載入的存放位元組上限。
 * @return 存放位元組。沒有 Replay、存放版本不是這個版本的程式讀得懂的版本，或超過上限時為 null。
 */
internal suspend fun SqliteHistoryStore.readStoredReplayBytes(matchId: String, maximumBytes: Int): ByteArray? = leasedTransaction {
    val size = database.historyReplayQueries.storedSize(matchId).awaitAsOneOrNull() ?: return@leasedTransaction null
    if (size.format_version.toStoredInt() != HistoryReplayPayloadCodec.FORMAT_VERSION || size.stored_bytes > maximumBytes.toLong()) return@leasedTransaction null
    database.historyReplayQueries.payloadForMatch(matchId).awaitAsOne().payload
}

/**
 * 以同一場保留的事件重建出的內容，換掉已確認損壞的 Replay，並移除那些事件。全部在同一筆交易中完成，失敗時維持原狀。
 *
 * - 交易中再次確認 Replay 仍是檢查過的那份內容、事件仍是重建所用的那些，因此不會覆蓋完好或較新的 Replay。
 * - 已保存的對局摘要維持不變；摘要與重建的內容不符時不替換，清單顯示的結果與打開的牌譜才不會矛盾。
 *
 * @param record 由事件建立並驗證過的封存資料。
 * @param damaged 檢查後確認損壞的存放位元組。
 * @param events 建立 [record] 所用的事件，依序號排列。
 * @return 重建的結果。
 */
internal suspend fun SqliteHistoryStore.repairReplay(record: HistoryArchiveRecord, damaged: ByteArray, events: List<PendingHistoryRecord>): ReplayRepairOutcome {
    val compressedReplay = onDispatcher { HistoryReplayPayloadCodec.compress(record.replayPayload) }
    return leasedWriteTransaction {
        val replays = database.historyReplayQueries
        val stored = replays.payloadForMatch(record.matchId).awaitAsOneOrNull()
        val unchanged = stored != null &&
            stored.format_version.toStoredInt() == HistoryReplayPayloadCodec.FORMAT_VERSION &&
            stored.payload.contentEquals(damaged) &&
            database.historyPendingEventQueries.selectForMatch(record.matchId).awaitAsList().map { it.toPendingRecord() } == events
        val excluded = isTombstoned(record.matchId) ||
            database.historyRecordingStopQueries.existsForMatch(record.matchId).awaitAsOne() ||
            database.historyGapQueries.existsForMatch(record.matchId).awaitAsOne()
        when {
            !unchanged || excluded -> ReplayRepairOutcome.CHANGED
            !hasSameSummary(record) -> ReplayRepairOutcome.SUMMARY_DIFFERS
            else -> {
                replays.updatePayload(payload = compressedReplay, matchId = record.matchId)
                database.historyPendingEventQueries.deleteForMatch(record.matchId)
                ReplayRepairOutcome.REPAIRED
            }
        }
    }
}

/**
 * 已保存的對局摘要是否與 [record] 相同。
 *
 * 不比較名次、維度與角色外觀：名次由規則推算，後兩者不是由事件取得。
 *
 * @param record 由事件建立的封存資料。
 * @return 牌桌、規則、起訖時間、每個座位的玩家與分數，以及每一局的起訖時間都相同時為 true。
 */
private suspend fun HistoryTransaction.hasSameSummary(record: HistoryArchiveRecord): Boolean {
    val match = database.historyMatchQueries.selectForMatch(record.matchId).awaitAsOneOrNull() ?: return false
    val sameMatch = match.status == COMPLETED_STATUS &&
        match.table_id == record.tableId &&
        match.rule_id == record.ruleId &&
        match.started_at_epoch_millis == record.startedAtEpochMillis &&
        match.ended_at_epoch_millis == record.endedAtEpochMillis
    if (!sameMatch) return false
    val scores = record.participantResults.associate { it.seatIndex to it.finalScore }
    val expectedSeats = record.participants.sortedBy { it.seatIndex }.map { SeatSummary(it.seatIndex, it.playerId, it.aiStrategyId, scores[it.seatIndex]) }
    val storedSeats = database.historyParticipantQueries.withResultsForMatch(record.matchId).awaitAsList()
        .map { SeatSummary(it.seat_index.toStoredInt(), it.player_id, it.ai_strategy_id, it.final_score?.toStoredInt()) }
    val storedRounds = database.historyRoundQueries.selectForMatch(record.matchId).awaitAsList()
        .map { HistoryRoundRecord(it.round_number.toStoredInt(), it.started_at_epoch_millis, it.ended_at_epoch_millis) }
    return storedSeats == expectedSeats && storedRounds == record.rounds
}

/**
 * 比對摘要時一個座位的內容。
 *
 * @property seatIndex 開局座位。
 * @property playerId 玩家 ID。
 * @property aiStrategyId AI 策略 key。真人玩家為 null。
 * @property finalScore 最終分數。沒有保存時為 null。
 */
private data class SeatSummary(val seatIndex: Int, val playerId: String, val aiStrategyId: String?, val finalScore: Int?)

/** 完整結束的對局在 `history_match` 中的狀態。 */
private const val COMPLETED_STATUS = "COMPLETED"

/** 封存交易的結果。 */
private sealed interface ArchiveOutcome {
    /** 已寫入新的封存。 */
    data object Archived : ArchiveOutcome

    /** 場次已清理，沒有寫入。 */
    data object Tombstoned : ArchiveOutcome

    /**
     * 同場已有 Replay，沒有寫入。
     *
     * @property formatVersion 既有內容的存放版本。
     * @property payload 既有內容的存放位元組。存放版本不支援時為空，不載入內容。
     */
    class Existing(val formatVersion: Int, val payload: ByteArray) : ArchiveOutcome
}

/**
 * 在目前的交易中寫入封存資料。
 *
 * @param record 已驗證完整的封存資料。
 * @param compressedReplay [HistoryArchiveRecord.replayPayload] 的存放位元組。
 * @return 寫入結果。
 */
private suspend fun HistoryTransaction.archiveInTransaction(record: HistoryArchiveRecord, compressedReplay: ByteArray): ArchiveOutcome {
    if (isTombstoned(record.matchId)) return ArchiveOutcome.Tombstoned
    check(!database.historyRecordingStopQueries.existsForMatch(record.matchId).awaitAsOne()) {
        "History replay cannot be archived after recording stopped"
    }
    val existing = database.historyReplayQueries.storedSize(record.matchId).awaitAsOneOrNull()
    if (existing != null) {
        val formatVersion = existing.format_version.toStoredInt()
        if (formatVersion != HistoryReplayPayloadCodec.FORMAT_VERSION) return ArchiveOutcome.Existing(formatVersion, ByteArray(0))
        return ArchiveOutcome.Existing(formatVersion, database.historyReplayQueries.payloadForMatch(record.matchId).awaitAsOne().payload)
    }
    check(!database.historyGapQueries.existsForMatch(record.matchId).awaitAsOne()) {
        "History replay cannot be archived with a known sequence gap"
    }
    database.historyReplayQueries.insert(
        match_id = record.matchId,
        format_version = HistoryReplayPayloadCodec.FORMAT_VERSION.toLong(),
        created_at_epoch_millis = record.endedAtEpochMillis,
        payload = compressedReplay,
    )
    database.historyMatchQueries.insert(
        match_id = record.matchId,
        table_id = record.tableId,
        rule_id = record.ruleId,
        dimension_id = record.dimensionId,
        status = COMPLETED_STATUS,
        started_at_epoch_millis = record.startedAtEpochMillis,
        ended_at_epoch_millis = record.endedAtEpochMillis,
    )
    record.participants.forEach { participant ->
        database.historyParticipantQueries.insert(
            match_id = record.matchId,
            seat_index = participant.seatIndex.toLong(),
            player_id = participant.playerId,
            ai_strategy_id = participant.aiStrategyId,
            character_appearance = participant.characterAppearance,
        )
    }
    database.historyResultProjectionQueries.insert(
        match_id = record.matchId,
        duration_millis = (record.endedAtEpochMillis - record.startedAtEpochMillis).takeIf { duration -> duration >= 0L },
    )
    record.participantResults.forEach { result ->
        database.historyParticipantResultQueries.insert(
            match_id = record.matchId,
            seat_index = result.seatIndex.toLong(),
            final_score = result.finalScore?.toLong(),
            final_rank = result.finalRank?.toLong(),
        )
    }
    record.rounds.forEach { round ->
        database.historyRoundQueries.insert(
            match_id = record.matchId,
            round_number = round.roundNumber.toLong(),
            started_at_epoch_millis = round.startedAtEpochMillis,
            ended_at_epoch_millis = round.endedAtEpochMillis,
        )
    }
    database.historyPendingEventQueries.deleteForMatch(record.matchId)
    return ArchiveOutcome.Archived
}

/**
 * 寫入終局摘要。已清理場次的延遲訊息會被安全忽略。
 *
 * @param terminals 權威狀態移除交易產生的終端摘要。
 */
internal suspend fun SqliteHistoryStore.recordTerminals(terminals: List<HistoryTerminalRecord>) {
    if (terminals.isEmpty()) return
    terminals.forEach {
        require(it.matchId.isNotBlank()) { "History match ID must not be blank" }
        require(it.tableId.isNotBlank()) { "History table ID must not be blank" }
    }
    leasedWriteTransaction {
        terminals.forEach { terminal ->
            if (isTombstoned(terminal.matchId)) return@forEach
            val queries = database.historyTerminalQueries
            queries.insertIgnoringDuplicate(
                match_id = terminal.matchId,
                table_id = terminal.tableId,
                ended_at_epoch_millis = terminal.endedAtEpochMillis,
                completed = terminal.completed.toStoredInteger(),
            )
            val existing = queries.selectByKey(match_id = terminal.matchId, table_id = terminal.tableId).awaitAsOne()
            check(
                existing.ended_at_epoch_millis == terminal.endedAtEpochMillis &&
                    existing.completed.toStoredBoolean() == terminal.completed,
            ) { "History terminal identity conflicts with existing content" }
        }
    }
}

/**
 * 讀取清理墓碑，供啟動時過濾延遲 outbox 訊息。
 *
 * @return 已清理對局的穩定 ID 集合。
 */
internal suspend fun SqliteHistoryStore.readTombstones(): Set<String> = leasedTransaction {
    database.historyTombstoneQueries.matchIds().awaitAsList().toSet()
}

/**
 * 讀取已有終止證據及部分紀錄診斷的 ID，不載入事件或 Replay payload。
 *
 * @return 已由 SQL 保存、可精確確認權威 metadata 的部分場次。
 */
internal suspend fun SqliteHistoryStore.readTerminalPartialIds(): Set<String> = leasedTransaction {
    val diagnosed = database.historyGapQueries.matchIds().awaitAsList().toSet() + database.historyRecordingStopQueries.matchIds().awaitAsList()
    database.historyTerminalQueries.selectAll().awaitAsList()
        .filter { !it.completed.toStoredBoolean() || it.match_id in diagnosed }
        .mapTo(mutableSetOf()) { it.match_id }
}
