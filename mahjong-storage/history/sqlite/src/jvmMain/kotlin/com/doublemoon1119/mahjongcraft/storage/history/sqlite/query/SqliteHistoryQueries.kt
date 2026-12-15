package com.doublemoon1119.mahjongcraft.storage.history.sqlite.query

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryParticipantResultTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryParticipantTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryRoundTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.MAX_CHARACTER_APPEARANCE_BYTES
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryStore
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.maintenance.toStoredMatchSummary
import org.jetbrains.exposed.v1.core.ColumnType
import org.jetbrains.exposed.v1.core.IntegerColumnType
import org.jetbrains.exposed.v1.core.LongColumnType
import org.jetbrains.exposed.v1.core.VarCharColumnType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.StatementType
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

/**
 * 以結束時間與對局 ID 執行有界 keyset 分頁，不載入未回傳的摘要列。
 *
 * @param limit 單頁筆數，會限制在 1 至 100。
 * @param cursor 上一頁最後一列的排序游標。
 * @param excludedMatchIds 應在 SQL 限制與分頁前排除的對局 ID。
 * @return 完整或已確認部分場次的摘要頁。
 */
internal fun SqliteHistoryStore.readSummaryPage(
    limit: Int = 20,
    cursor: HistorySummaryCursor? = null,
    excludedMatchIds: Set<String> = emptySet(),
): HistorySummaryPage = leasedTransaction {
    val boundedLimit = limit.coerceIn(1, 100)
    val excluded = excludedMatchIds.joinToString(",") { "?" }
    val exclusionSql = if (excluded.isEmpty()) "" else "AND match_id NOT IN ($excluded)"
    val cursorSql = if (cursor == null) {
        ""
    } else {
        "AND (ended_at_epoch_millis > ? OR (ended_at_epoch_millis = ? AND match_id > ?))"
    }
    val sql = """
        WITH terminals AS (
            SELECT *, ROW_NUMBER() OVER (PARTITION BY match_id ORDER BY ended_at_epoch_millis DESC, table_id ASC) AS row_rank
            FROM history_terminal
        ), candidates AS (
            SELECT m.match_id, 'COMPLETED' AS state, m.started_at_epoch_millis,
                m.ended_at_epoch_millis, m.rule_id, m.table_id, m.dimension_id
            FROM history_match m
            JOIN history_replay r ON r.match_id = m.match_id
            WHERE m.status = 'COMPLETED' AND m.ended_at_epoch_millis IS NOT NULL
                AND NOT EXISTS (SELECT 1 FROM history_tombstone z WHERE z.match_id = m.match_id)
            UNION ALL
            SELECT t.match_id, 'PARTIAL', m.started_at_epoch_millis,
                COALESCE(m.ended_at_epoch_millis, t.ended_at_epoch_millis),
                m.rule_id, COALESCE(m.table_id, t.table_id), m.dimension_id
            FROM terminals t
            LEFT JOIN history_match m ON m.match_id = t.match_id
            WHERE t.row_rank = 1
                AND NOT EXISTS (SELECT 1 FROM history_replay r JOIN history_match c ON c.match_id = r.match_id
                    WHERE r.match_id = t.match_id AND c.status = 'COMPLETED' AND c.ended_at_epoch_millis IS NOT NULL)
                AND (EXISTS (SELECT 1 FROM history_terminal i WHERE i.match_id = t.match_id AND i.completed = 0)
                    OR EXISTS (SELECT 1 FROM history_gap g WHERE g.match_id = t.match_id)
                    OR EXISTS (SELECT 1 FROM history_recording_stop s WHERE s.match_id = t.match_id))
                AND NOT EXISTS (SELECT 1 FROM history_tombstone z WHERE z.match_id = t.match_id)
        )
        SELECT match_id, state, started_at_epoch_millis, ended_at_epoch_millis, rule_id, table_id, dimension_id
        FROM candidates
        WHERE 1 = 1 $exclusionSql $cursorSql
        ORDER BY ended_at_epoch_millis ASC, match_id ASC
        LIMIT ${boundedLimit + 1}
    """.trimIndent()
    val rows = mutableListOf<HistoryStoredMatchSummary>()
    val arguments = excludedMatchIds.map { VarCharColumnType() to it } + if (cursor == null) {
        emptyList()
    } else {
        listOf(
            LongColumnType() to cursor.endedAtEpochMillis,
            LongColumnType() to cursor.endedAtEpochMillis,
            VarCharColumnType() to cursor.matchId,
        )
    }
    exec(sql, arguments, explicitStatementType = StatementType.SELECT) { result ->
        while (result.next()) rows += result.toStoredMatchSummary()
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
fun SqliteHistoryStore.readHistoryQueryPage(query: SqliteHistoryQuery): SqliteHistoryQueryPage = leasedTransaction {
    require(query.pageSize in 1..50) { "History query page size is out of range" }
    val arguments = mutableListOf<Pair<ColumnType<*>, Any?>>()

    /**
     * 將識別碼作為參數綁定，不將外部字串插入 SQL。
     *
     * @param value 識別碼或穩定狀態字串。
     */
    fun bindString(value: String) {
        arguments += VarCharColumnType() to value
    }

    /**
     * 將時間與游標值作為參數綁定。
     *
     * @param value 時間或排序界限。
     */
    fun bindLong(value: Long) {
        arguments += LongColumnType() to value
    }

    /**
     * 將名次界限作為參數綁定。
     *
     * @param value 名次界限。
     */
    fun bindInt(value: Int) {
        arguments += IntegerColumnType() to value
    }
    val endedExpression = "COALESCE(m.ended_at_epoch_millis, (SELECT MAX(t.ended_at_epoch_millis) FROM history_terminal t WHERE t.match_id = m.match_id))"
    val durationExpression = "CASE WHEN $endedExpression IS NULL OR m.started_at_epoch_millis IS NULL OR $endedExpression < m.started_at_epoch_millis THEN NULL ELSE $endedExpression - m.started_at_epoch_millis END"
    val outcomeExpression = "CASE WHEN (m.status = 'COMPLETED' AND EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)) OR EXISTS (SELECT 1 FROM history_terminal t WHERE t.match_id = m.match_id AND t.completed = 1) THEN 'COMPLETED' WHEN EXISTS (SELECT 1 FROM history_terminal t WHERE t.match_id = m.match_id AND t.completed = 0) THEN 'INTERRUPTED' ELSE NULL END"
    val conditions = mutableListOf<String>()
    conditions += "NOT EXISTS (SELECT 1 FROM history_tombstone z WHERE z.match_id = m.match_id)"
    if (!query.includeAll) {
        conditions += "EXISTS (SELECT 1 FROM history_participant member WHERE member.match_id = m.match_id)"
    }
    conditions += "((m.status = 'COMPLETED' AND m.ended_at_epoch_millis IS NOT NULL AND EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)) OR EXISTS (SELECT 1 FROM history_terminal t WHERE t.match_id = m.match_id))"
    query.excludedMatchIds.takeIf { it.isNotEmpty() }?.let { ids ->
        conditions += "m.match_id NOT IN (${ids.joinToString(",") { "?" }})"
        ids.forEach(::bindString)
    }
    query.matchId?.let {
        conditions += "m.match_id = ?"
        bindString(it)
    }
    query.participantIds?.let { participantIds ->
        if (participantIds.isEmpty()) {
            conditions += "1 = 0"
        } else {
            conditions += "EXISTS (SELECT 1 FROM history_participant named WHERE named.match_id = m.match_id AND named.player_id IN (${participantIds.joinToString(",") { "?" }}))"
            participantIds.forEach(::bindString)
        }
    }
    if (!query.includeAll) {
        val playerId = query.playerId ?: error("Own history query requires a player ID")
        conditions += "EXISTS (SELECT 1 FROM history_participant owner WHERE owner.match_id = m.match_id AND owner.player_id = ?)"
        bindString(playerId)
    }
    query.ruleId?.let {
        conditions += "m.rule_id = ?"
        bindString(it)
    }
    query.outcome?.let {
        conditions += "($outcomeExpression) = ?"
        bindString(if (it == SqliteHistoryOutcomeFilter.NORMAL_COMPLETED) "COMPLETED" else "INTERRUPTED")
    }
    query.aiFilter?.let {
        conditions += if (it == SqliteHistoryAiFilter.CONTAINS_AI) {
            "EXISTS (SELECT 1 FROM history_participant ai WHERE ai.match_id = m.match_id AND ai.ai_strategy_id IS NOT NULL)"
        } else {
            // 部分索引不能證明已列出所有參與者，因此不能由未見 AI 推論整場沒有 AI。
            "EXISTS (SELECT 1 FROM history_replay complete WHERE complete.match_id = m.match_id) AND " +
                "EXISTS (SELECT 1 FROM history_participant known WHERE known.match_id = m.match_id) AND " +
                "NOT EXISTS (SELECT 1 FROM history_participant ai WHERE ai.match_id = m.match_id AND ai.ai_strategy_id IS NOT NULL)"
        }
    }
    query.integrityFilter?.let {
        conditions += if (it == SqliteHistoryIntegrityFilter.COMPLETE) {
            "EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)"
        } else {
            "NOT EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)"
        }
    }
    query.endedAtLowerInclusive?.let {
        conditions += "$endedExpression >= ?"
        bindLong(it)
    }
    query.endedAtUpperExclusive?.let {
        conditions += "$endedExpression < ?"
        bindLong(it)
    }
    val resultJoin = "LEFT JOIN history_participant_result opr ON opr.match_id = m.match_id AND opr.seat_index = owner.seat_index"
    val ownRank = "opr.final_rank"
    val ownScore = "opr.final_score"
    query.minimumRank?.let {
        conditions += "$ownRank >= ?"
        bindInt(it)
    }
    query.maximumRank?.let {
        conditions += "$ownRank <= ?"
        bindInt(it)
    }
    val sortExpression = when (query.sortField) {
        SqliteHistorySortField.ENDED_AT -> endedExpression
        SqliteHistorySortField.DURATION -> durationExpression
        SqliteHistorySortField.OWN_RANK -> ownRank
        SqliteHistorySortField.OWN_SCORE -> ownScore
    }
    val filterConditions = conditions.toList()
    val filterArguments = arguments.toList()
    val backward = query.direction == SqliteHistoryPageDirection.BEFORE
    val ascending = query.sortDirection == SqliteHistorySortDirection.ASC

    /**
     * 建立游標一側的條件。讀頁與計算第一筆的位置共用相同的排序比較。
     *
     * @param cursor 排序值及對局 ID。
     * @param before 是否篩選顯示順序中在游標之前的列。
     * @return 條件與其參數。
     */
    fun cursorPredicate(cursor: SqliteHistoryCursor, before: Boolean): Pair<String, List<Pair<ColumnType<*>, Any?>>> {
        require(cursor.nullBucket == (cursor.sortValue == null)) { "History cursor null bucket does not match sort value" }
        val matchId = VarCharColumnType() to cursor.matchId
        val value = cursor.sortValue
        if (value == null) {
            val condition = if (before) "($sortExpression IS NOT NULL OR m.match_id < ?)" else "($sortExpression IS NULL AND m.match_id > ?)"
            return condition to listOf(matchId)
        }
        val comparator = if (ascending != before) ">" else "<"
        val idComparator = if (before) "<" else ">"
        val comparison = "$sortExpression $comparator ? OR ($sortExpression = ? AND m.match_id $idComparator ?)"
        val condition = if (before) "($sortExpression IS NOT NULL AND ($comparison))" else "($sortExpression IS NULL OR $comparison)"
        val sortValue = LongColumnType() to value
        return condition to listOf(sortValue, sortValue, matchId)
    }
    query.cursor?.let { cursor ->
        val (predicate, bindings) = cursorPredicate(cursor, before = backward)
        conditions += predicate
        arguments += bindings
    }
    val nullOrder = "CASE WHEN $sortExpression IS NULL THEN 1 ELSE 0 END ${if (backward) "DESC" else "ASC"}"
    val valueOrder = "$sortExpression ${if (ascending != backward) "ASC" else "DESC"}"
    val idOrder = "m.match_id ${if (backward) "DESC" else "ASC"}"
    val source = """
        FROM (
            SELECT match_id, table_id, rule_id, dimension_id, status,
                started_at_epoch_millis, ended_at_epoch_millis
            FROM history_match
            UNION ALL
            SELECT t.match_id, MIN(t.table_id) AS table_id, NULL AS rule_id, NULL AS dimension_id,
                CASE WHEN MAX(t.completed) = 1 THEN 'COMPLETED' ELSE 'INTERRUPTED' END AS status,
                NULL AS started_at_epoch_millis, MAX(t.ended_at_epoch_millis) AS ended_at_epoch_millis
            FROM history_terminal t
            WHERE NOT EXISTS (SELECT 1 FROM history_match existing WHERE existing.match_id = t.match_id)
            GROUP BY t.match_id
        ) m
        LEFT JOIN history_participant owner ON owner.match_id = m.match_id
            ${if (query.includeAll) "AND owner.seat_index = (SELECT MIN(seat_index) FROM history_participant first_owner WHERE first_owner.match_id = m.match_id)" else "AND owner.player_id = ?"}
        $resultJoin
    """.trimIndent()
    val ownerArguments = if (query.includeAll) emptyList() else listOf(VarCharColumnType() to (query.playerId ?: error("Own history query requires a player ID")))

    /**
     * 計算這次資料庫交易中符合篩選及額外位置條件的筆數。
     *
     * @param extraPredicate 選擇性的位置條件與參數。
     * @return 符合條件的筆數。
     */
    fun countMatching(extraPredicate: Pair<String, List<Pair<ColumnType<*>, Any?>>>? = null): Int {
        val predicates = filterConditions + listOfNotNull(extraPredicate?.first)
        var count = 0
        exec(
            stmt = "SELECT COUNT(*) AS total $source WHERE ${predicates.joinToString(" AND ")}",
            args = ownerArguments + filterArguments + extraPredicate?.second.orEmpty(),
            explicitStatementType = StatementType.SELECT,
        ) { result ->
            if (result.next()) count = result.getInt("total")
        }
        return count
    }
    val totalCount = countMatching()
    val sql = """
        SELECT m.match_id, m.table_id, m.status, m.started_at_epoch_millis, m.ended_at_epoch_millis, m.rule_id,
            $endedExpression AS ended_value,
            $sortExpression AS sort_value,
            $durationExpression AS duration_value,
            $ownRank AS own_rank, $ownScore AS own_score,
            CASE WHEN EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)
                THEN 'COMPLETE' ELSE 'INCOMPLETE' END AS integrity,
            $outcomeExpression AS outcome,
            owner.player_id AS owner_player_id, owner.seat_index AS owner_seat_index
        $source
        WHERE ${conditions.joinToString(" AND ")}
        ORDER BY $nullOrder, $valueOrder, $idOrder
        LIMIT ${query.pageSize}
    """.trimIndent()
    val rows = mutableListOf<SqliteHistoryQueryEntry>()
    exec(sql, ownerArguments + arguments, explicitStatementType = StatementType.SELECT) { result ->
        while (result.next()) {
            val matchId = result.getString("match_id")
            val participants = queryParticipants(matchId)
            val rounds = HistoryRoundTable.selectAll().where { HistoryRoundTable.matchId eq matchId }
                .orderBy(HistoryRoundTable.roundNumber)
                .map {
                    HistoryQueryRound(
                        roundNumber = it[HistoryRoundTable.roundNumber],
                        startedAtEpochMillis = it[HistoryRoundTable.startedAtEpochMillis],
                        endedAtEpochMillis = it[HistoryRoundTable.endedAtEpochMillis],
                    )
                }
            val ended = result.getLong("ended_value").let { if (result.wasNull()) null else it }
            val started = result.getLong("started_at_epoch_millis").let { if (result.wasNull()) null else it }
            rows += SqliteHistoryQueryEntry(
                matchId = matchId,
                tableId = result.getString("table_id"),
                state = if (result.getString("integrity") == "COMPLETE") HistoryStoredMatchState.COMPLETED else HistoryStoredMatchState.PARTIAL,
                outcome = SqliteHistoryMatchOutcome.valueOf(result.getString("outcome")),
                startedAtEpochMillis = started,
                endedAtEpochMillis = ended,
                ruleId = result.getString("rule_id"),
                durationMillis = result.getLong("duration_value").let { if (result.wasNull()) null else it },
                participants = participants,
                ownFinalScore = result.getInt("own_score").let { if (result.wasNull()) null else it },
                ownFinalRank = result.getInt("own_rank").let { if (result.wasNull()) null else it },
                rounds = rounds,
            )
        }
    }
    val entries = if (backward) rows.asReversed().toList() else rows
    if (entries.isEmpty() && query.cursor != null && totalCount > 0) {
        // 游標一側的列都已被清理時，改回最接近的有效頁：往後翻改回最後一頁，往前翻改回第一頁。
        val nearest = if (backward) SqliteHistoryPageDirection.AFTER else SqliteHistoryPageDirection.BEFORE
        return@leasedTransaction readHistoryQueryPage(query.copy(cursor = null, direction = nearest))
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
        else -> countMatching(cursorPredicate(positionOf(entries.first()), before = true)) + 1
    }
    // 兩側是否還有資料只看本頁在排序中的位置：前面有列才有上一頁，後面有列才有下一頁，不看翻頁的方向。
    val hasEntriesBefore = entries.isNotEmpty() && firstEntryIndex > 1
    val hasEntriesAfter = entries.isNotEmpty() && firstEntryIndex + entries.size - 1 < totalCount
    SqliteHistoryQueryPage(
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
internal fun SqliteHistoryStore.readCharacterAppearances(matchId: String): Map<String, String> = leasedTransaction {
    TransactionManager.current().exec(
        stmt = "SELECT player_id, CASE WHEN length(CAST(character_appearance AS BLOB)) <= ? THEN character_appearance ELSE NULL END " +
            "FROM history_participant WHERE match_id = ? AND character_appearance IS NOT NULL LIMIT 4",
        args = listOf(IntegerColumnType() to MAX_CHARACTER_APPEARANCE_BYTES, VarCharColumnType() to matchId),
    ) { rows ->
        buildMap {
            while (rows.next()) {
                val encoded = rows.getString(2)
                if (encoded != null) put(rows.getString(1), encoded)
            }
        }
    }.orEmpty()
}

/**
 * 在目前交易中讀取單一對局的參與者摘要。
 *
 * @param matchId 已通過查詢範圍與公開條件的對局 ID。
 * @return 依開局座位排序的參與者及可證實結果。
 */
private fun SqliteHistoryStore.queryParticipants(matchId: String): List<HistoryQueryParticipant> = HistoryParticipantTable.selectAll().where { HistoryParticipantTable.matchId eq matchId }
    .orderBy(HistoryParticipantTable.seatIndex)
    .map {
        val result = HistoryParticipantResultTable.selectAll().where {
            (HistoryParticipantResultTable.matchId eq matchId) and
                (HistoryParticipantResultTable.seatIndex eq it[HistoryParticipantTable.seatIndex])
        }.singleOrNull()
        HistoryQueryParticipant(
            seatIndex = it[HistoryParticipantTable.seatIndex],
            playerId = it[HistoryParticipantTable.playerId],
            aiStrategyId = it[HistoryParticipantTable.aiStrategyId],
            finalScore = result?.get(HistoryParticipantResultTable.finalScore),
            finalRank = result?.get(HistoryParticipantResultTable.finalRank),
        )
    }
