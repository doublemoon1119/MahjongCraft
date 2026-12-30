package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqlArgument
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqlStatement

/**
 * 以結束時間與對局 ID 做 keyset 分頁的摘要查詢，多取一列以判斷是否還有下一頁。
 *
 * 欄位依序為 match_id、state、started_at、ended_at、rule_id、table_id、dimension_id。
 *
 * @param limit 單頁筆數，會限制在 1 至 100。
 * @param cursor 上一頁最後一列的排序游標。
 * @param excludedMatchIds 應在 SQL 限制與分頁前排除的對局 ID。
 * @return 查詢與依序綁定的參數。
 */
internal fun historySummaryPageStatement(
    limit: Int,
    cursor: HistorySummaryCursor?,
    excludedMatchIds: Set<String>,
): SqlStatement {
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
    val arguments = excludedMatchIds.map(SqlArgument::Text) + if (cursor == null) {
        emptyList()
    } else {
        listOf(
            SqlArgument.Integer(cursor.endedAtEpochMillis),
            SqlArgument.Integer(cursor.endedAtEpochMillis),
            SqlArgument.Text(cursor.matchId),
        )
    }
    return SqlStatement(sql = sql, arguments = arguments)
}
