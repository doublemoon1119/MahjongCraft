package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryGenerationReceipt

/**
 * 已記錄終局時間的場次 ID，不讀取其他欄位。
 *
 * @return 場次 ID。
 */
internal fun SqliteHistoryStore.readTerminalIds(): Set<String> = leasedTransaction {
    historyDatabase.historyTerminalQueries.matchIds().executeAsList().toSet()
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
        historyDatabase.historyTerminalQueries.selectIn(matchIds).executeAsList()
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
internal fun SqliteHistoryStore.readReplayIds(): Set<String> = leasedTransaction {
    historyDatabase.historyReplayQueries.matchIds().executeAsList().toSet()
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
internal fun SqliteHistoryStore.readReplayPayload(matchId: String, maximumBytes: Int): HistoryReplayPayloadRead {
    require(matchId.isNotBlank()) { "History match ID must not be blank" }
    require(maximumBytes > 0) { "History replay size limit must be positive" }
    var stored = ByteArray(0)
    var formatVersion = HistoryReplayPayloadCodec.FORMAT_VERSION
    val rejected = leasedTransaction {
        val queries = historyDatabase.historyReplayQueries
        val size = queries.storedSize(matchId).executeAsOneOrNull() ?: return@leasedTransaction HistoryReplayPayloadRead.Missing
        formatVersion = size.format_version.toStoredInt()
        if (formatVersion != HistoryReplayPayloadCodec.FORMAT_VERSION) return@leasedTransaction HistoryReplayPayloadRead.Unsupported(formatVersion)
        if (size.stored_bytes > maximumBytes.toLong()) return@leasedTransaction HistoryReplayPayloadRead.TooLarge
        stored = queries.payloadForMatch(matchId).executeAsOne().payload
        null
    }
    val read = rejected ?: HistoryReplayPayloadCodec.decode(formatVersion, stored, maximumBytes)
    when (read) {
        is HistoryReplayPayloadRead.Unreadable -> logger.warn("History replay payload for match {} cannot be restored", matchId, read.cause)
        is HistoryReplayPayloadRead.Unsupported ->
            logger.warn("History replay for match {} uses storage version {}, which this MahjongCraft cannot read; the row is kept", matchId, read.formatVersion)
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
internal fun SqliteHistoryStore.readArchiveStatusEvidence(matchId: String): HistoryArchiveStatusEvidence = leasedTransaction {
    val database = historyDatabase
    val replay = database.historyReplayQueries.existsForMatch(matchId).executeAsOne()
    val tombstone = isTombstoned(matchId)
    val pending = database.historyPendingEventQueries.existsForMatch(matchId).executeAsOne()
    val failed = database.historyGapQueries.existsForMatch(matchId).executeAsOne() ||
        database.historyRecordingStopQueries.existsForMatch(matchId).executeAsOne() ||
        database.historyTerminalQueries.hasIncomplete(matchId).executeAsOne()
    val participants = database.historyParticipantQueries.playerIdsForMatch(matchId).executeAsList().toSet()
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
            val database = historyDatabase
            database.historyReplayQueries.storedBytesByMatchIn(matchIds).executeAsList().forEach { sizes[it.match_id] = it.stored_bytes }
            pruned += database.historyTombstoneQueries.matchIdsIn(matchIds).executeAsList()
            unarchivable += database.historyArchiveStatusQueries.unarchivableMatchIdsIn(matchIds).executeAsList()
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
 * - 既有內容無法還原、存放版本不是這個版本的程式讀得懂的版本，或解壓後超過 [HISTORY_REPLAY_QUERY_BYTES] 時，視為內容
 *   衝突，不覆寫既有內容。
 *
 * @param record 已驗證完整的封存資料。
 * @return 新封存成功時為 `true`。已清理或相同 Replay 已存在時為 `false`。
 */
internal fun SqliteHistoryStore.archive(record: HistoryArchiveRecord): Boolean {
    val compressedReplay = HistoryReplayPayloadCodec.compress(record.replayPayload)
    return leasedWriteTransaction { archiveInTransaction(record, compressedReplay) }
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
    val database = historyDatabase
    check(!database.historyRecordingStopQueries.existsForMatch(record.matchId).executeAsOne()) {
        "History replay cannot be archived after recording stopped"
    }
    val existing = database.historyReplayQueries.storedSize(record.matchId).executeAsOneOrNull()
    if (existing != null) {
        val supported = existing.format_version.toStoredInt() == HistoryReplayPayloadCodec.FORMAT_VERSION
        val restored = if (supported) {
            val stored = database.historyReplayQueries.payloadForMatch(record.matchId).executeAsOne()
            HistoryReplayPayloadCodec.decode(stored.format_version.toStoredInt(), stored.payload, HISTORY_REPLAY_QUERY_BYTES)
        } else {
            null
        }
        check(restored == HistoryReplayPayloadRead.Found(record.replayPayload)) { "History replay identity conflicts with existing content" }
        return false
    }
    check(!database.historyGapQueries.existsForMatch(record.matchId).executeAsOne()) {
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
        status = "COMPLETED",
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
    leasedWriteTransaction {
        terminals.forEach { terminal ->
            if (isTombstoned(terminal.matchId)) return@forEach
            val queries = historyDatabase.historyTerminalQueries
            queries.insertIgnoringDuplicate(
                match_id = terminal.matchId,
                table_id = terminal.tableId,
                ended_at_epoch_millis = terminal.endedAtEpochMillis,
                completed = terminal.completed.toStoredInteger(),
            )
            val existing = queries.selectByKey(match_id = terminal.matchId, table_id = terminal.tableId).executeAsOne()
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
internal fun SqliteHistoryStore.readTombstones(): Set<String> = leasedTransaction {
    historyDatabase.historyTombstoneQueries.matchIds().executeAsList().toSet()
}

/**
 * 讀取已有終止證據及部分紀錄診斷的 ID，不載入事件或 Replay payload。
 *
 * @return 已由 SQL 保存、可精確確認權威 metadata 的部分場次。
 */
internal fun SqliteHistoryStore.readTerminalPartialIds(): Set<String> = leasedTransaction {
    val database = historyDatabase
    val diagnosed = database.historyGapQueries.matchIds().executeAsList().toSet() + database.historyRecordingStopQueries.matchIds().executeAsList()
    database.historyTerminalQueries.selectAll().executeAsList()
        .filter { !it.completed.toStoredBoolean() || it.match_id in diagnosed }
        .mapTo(mutableSetOf()) { it.match_id }
}
