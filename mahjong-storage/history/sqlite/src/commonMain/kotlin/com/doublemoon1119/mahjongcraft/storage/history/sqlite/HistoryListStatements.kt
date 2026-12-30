package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqlArgument
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqlStatement

/**
 * 歷史清單查詢的 SQL 與綁定參數。
 *
 * - 篩選、排序與游標條件都由固定的 SQL 片段組成；識別碼、時間、名次等外部值一律以參數綁定，不插入 SQL 文字。
 * - 只組出 SQL，不執行；由資料庫邊界在交易中執行。
 *
 * @property query 已完成權限驗證、範圍限制與游標驗證的查詢。
 */
internal class HistoryListStatements(private val query: SqliteHistoryQuery) {
    /** 是否往前翻頁：以相反順序查詢，讀完再反轉成顯示順序。 */
    val backward: Boolean = query.direction == SqliteHistoryPageDirection.BEFORE

    /** 排序是否由小到大。 */
    private val ascending = query.sortDirection == SqliteHistorySortDirection.ASC

    /** 排序依據的 SQL 運算式。 */
    private val sortExpression = when (query.sortField) {
        SqliteHistorySortField.ENDED_AT -> ENDED_EXPRESSION
        SqliteHistorySortField.DURATION -> DURATION_EXPRESSION
        SqliteHistorySortField.OWN_RANK -> OWN_RANK
        SqliteHistorySortField.OWN_SCORE -> OWN_SCORE
    }

    /** 綁定在 [source] 中查詢者參數的值；查看全部時沒有。 */
    private val ownerArguments = if (query.includeAll) {
        emptyList()
    } else {
        listOf(SqlArgument.Text(query.playerId ?: error("Own history query requires a player ID")))
    }

    /** 對局列的來源：已封存的對局，加上只有終點紀錄的對局，並接上查詢者的座位與結果。 */
    private val source = """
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
        $RESULT_JOIN
    """.trimIndent()

    /** 篩選條件，以 AND 連接。 */
    private val filterConditions: List<String>

    /** 篩選條件依序綁定的參數。 */
    private val filterArguments: List<SqlArgument>

    init {
        require(query.pageSize in 1..50) { "History query page size is out of range" }
        val conditions = mutableListOf<String>()
        val arguments = mutableListOf<SqlArgument>()

        /**
         * 將識別碼作為參數綁定，不將外部字串插入 SQL。
         *
         * @param value 識別碼或穩定狀態字串。
         */
        fun bindString(value: String) {
            arguments += SqlArgument.Text(value)
        }

        /**
         * 將時間與游標值作為參數綁定。
         *
         * @param value 時間或排序界限。
         */
        fun bindLong(value: Long) {
            arguments += SqlArgument.Integer(value)
        }

        /**
         * 將名次界限作為參數綁定。
         *
         * @param value 名次界限。
         */
        fun bindInt(value: Int) {
            arguments += SqlArgument.Integer(value.toLong())
        }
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
            conditions += "($OUTCOME_EXPRESSION) = ?"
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
            conditions += "$ENDED_EXPRESSION >= ?"
            bindLong(it)
        }
        query.endedAtUpperExclusive?.let {
            conditions += "$ENDED_EXPRESSION < ?"
            bindLong(it)
        }
        query.minimumRank?.let {
            conditions += "$OWN_RANK >= ?"
            bindInt(it)
        }
        query.maximumRank?.let {
            conditions += "$OWN_RANK <= ?"
            bindInt(it)
        }
        filterConditions = conditions
        filterArguments = arguments
    }

    /**
     * 計算符合篩選條件的筆數；有 [position] 時只計算同時符合它的列。
     *
     * @param position 選擇性的位置條件，例如 [cursorPredicate] 的結果。
     * @return 單一欄位 `total` 的 COUNT 查詢。
     */
    fun count(position: SqlStatement? = null): SqlStatement {
        val predicates = filterConditions + listOfNotNull(position?.sql)
        return SqlStatement(
            sql = "SELECT COUNT(*) AS total $source WHERE ${predicates.joinToString(" AND ")}",
            arguments = ownerArguments + filterArguments + position?.arguments.orEmpty(),
        )
    }

    /**
     * 讀取一頁的查詢：篩選條件加上查詢游標那一側的條件，依排序值是否為 null、排序值、對局 ID 排序。
     *
     * 欄位依序為 match_id、table_id、status、started_at、ended_at、rule_id、ended_value、sort_value、duration_value、
     * own_rank、own_score、integrity、outcome、owner_player_id、owner_seat_index。
     *
     * @return 最多 [SqliteHistoryQuery.pageSize] 列的查詢。
     */
    fun page(): SqlStatement {
        val cursorCondition = query.cursor?.let { cursorPredicate(it, before = backward) }
        val nullOrder = "CASE WHEN $sortExpression IS NULL THEN 1 ELSE 0 END ${if (backward) "DESC" else "ASC"}"
        val valueOrder = "$sortExpression ${if (ascending != backward) "ASC" else "DESC"}"
        val idOrder = "m.match_id ${if (backward) "DESC" else "ASC"}"
        val sql = """
            SELECT m.match_id, m.table_id, m.status, m.started_at_epoch_millis, m.ended_at_epoch_millis, m.rule_id,
                $ENDED_EXPRESSION AS ended_value,
                $sortExpression AS sort_value,
                $DURATION_EXPRESSION AS duration_value,
                $OWN_RANK AS own_rank, $OWN_SCORE AS own_score,
                CASE WHEN EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)
                    THEN 'COMPLETE' ELSE 'INCOMPLETE' END AS integrity,
                $OUTCOME_EXPRESSION AS outcome,
                owner.player_id AS owner_player_id, owner.seat_index AS owner_seat_index
            $source
            WHERE ${(filterConditions + listOfNotNull(cursorCondition?.sql)).joinToString(" AND ")}
            ORDER BY $nullOrder, $valueOrder, $idOrder
            LIMIT ${query.pageSize}
        """.trimIndent()
        return SqlStatement(sql = sql, arguments = ownerArguments + filterArguments + cursorCondition?.arguments.orEmpty())
    }

    fun cursorPredicate(cursor: SqliteHistoryCursor, before: Boolean): SqlStatement {
        require(cursor.nullBucket == (cursor.sortValue == null)) { "History cursor null bucket does not match sort value" }
        val matchId = SqlArgument.Text(cursor.matchId)
        val value = cursor.sortValue
        if (value == null) {
            val condition = if (before) "($sortExpression IS NOT NULL OR m.match_id < ?)" else "($sortExpression IS NULL AND m.match_id > ?)"
            return SqlStatement(condition, listOf(matchId))
        }
        val comparator = if (ascending != before) ">" else "<"
        val idComparator = if (before) "<" else ">"
        val comparison = "$sortExpression $comparator ? OR ($sortExpression = ? AND m.match_id $idComparator ?)"
        val condition = if (before) "($sortExpression IS NOT NULL AND ($comparison))" else "($sortExpression IS NULL OR $comparison)"
        val sortValue = SqlArgument.Integer(value)
        return SqlStatement(condition, listOf(sortValue, sortValue, matchId))
    }

    private companion object {
        /** 對局結束時間：已封存的結束時間，沒有時取最晚的終點時間。 */
        const val ENDED_EXPRESSION = "COALESCE(m.ended_at_epoch_millis, (SELECT MAX(t.ended_at_epoch_millis) FROM history_terminal t WHERE t.match_id = m.match_id))"

        /** 對局長度；開始或結束時間不明，或結束早於開始時為 null。 */
        const val DURATION_EXPRESSION = "CASE WHEN $ENDED_EXPRESSION IS NULL OR m.started_at_epoch_millis IS NULL OR $ENDED_EXPRESSION < m.started_at_epoch_millis THEN NULL ELSE $ENDED_EXPRESSION - m.started_at_epoch_millis END"

        /** 對局結果：正常結束、中斷，或無法證實時為 null。 */
        const val OUTCOME_EXPRESSION = "CASE WHEN (m.status = 'COMPLETED' AND EXISTS (SELECT 1 FROM history_replay r WHERE r.match_id = m.match_id)) OR EXISTS (SELECT 1 FROM history_terminal t WHERE t.match_id = m.match_id AND t.completed = 1) THEN 'COMPLETED' WHEN EXISTS (SELECT 1 FROM history_terminal t WHERE t.match_id = m.match_id AND t.completed = 0) THEN 'INTERRUPTED' ELSE NULL END"

        /** 接上查詢者那一席的最終結果。 */
        const val RESULT_JOIN = "LEFT JOIN history_participant_result opr ON opr.match_id = m.match_id AND opr.seat_index = owner.seat_index"

        /** 查詢者的最終名次。 */
        const val OWN_RANK = "opr.final_rank"

        /** 查詢者的最終分數。 */
        const val OWN_SCORE = "opr.final_score"
    }
}
