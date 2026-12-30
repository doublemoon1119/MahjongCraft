package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqlArgument
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqlStatement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 歷史清單與摘要頁的 SQL 只由固定片段組成，外部值一律依佔位符順序綁定。 */
class HistorySqlStatementTest {
    /** 玩家、規則、對局與游標等外部字串只出現在參數裡，不寫進 SQL；參數依條件出現的順序綁定。 */
    @Test
    fun `external values are bound and never written into the sql`() {
        val query = SqliteHistoryQuery(
            playerId = hostile("player"),
            includeAll = false,
            sortField = SqliteHistorySortField.ENDED_AT,
            sortDirection = SqliteHistorySortDirection.DESC,
            ruleId = hostile("rule"),
            excludedMatchIds = setOf(hostile("excluded")),
            matchId = hostile("match"),
            participantIds = setOf(hostile("participant")),
            cursor = SqliteHistoryCursor(sortValue = 5L, matchId = hostile("cursor"), nullBucket = false),
        )
        val statements = HistoryListStatements(query)

        listOf(statements.page(), statements.count()).forEach { statement ->
            assertFalse(HOSTILE_MARKER in statement.sql, statement.sql)
            assertPlaceholdersMatch(statement)
        }
        assertEquals(
            expected = listOf(
                SqlArgument.Text(hostile("player")),
                SqlArgument.Text(hostile("excluded")),
                SqlArgument.Text(hostile("match")),
                SqlArgument.Text(hostile("participant")),
                SqlArgument.Text(hostile("player")),
                SqlArgument.Text(hostile("rule")),
                SqlArgument.Integer(5L),
                SqlArgument.Integer(5L),
                SqlArgument.Text(hostile("cursor")),
            ),
            actual = statements.page().arguments,
        )
    }

    /** 每種排序、方向、篩選與游標組合，佔位符的數量都等於參數的數量。 */
    @Test
    fun `every combination binds one argument per placeholder`() {
        val cursors = listOf(
            null,
            SqliteHistoryCursor(sortValue = 7L, matchId = MATCH_ID, nullBucket = false),
            SqliteHistoryCursor(sortValue = null, matchId = MATCH_ID, nullBucket = true),
        )
        SqliteHistorySortField.entries.forEach { sortField ->
            SqliteHistorySortDirection.entries.forEach { sortDirection ->
                SqliteHistoryPageDirection.entries.forEach { direction ->
                    cursors.forEach { cursor ->
                        listOf(false, true).forEach { filtered ->
                            listOf(false, true).forEach { includeAll ->
                                val statements = HistoryListStatements(query(sortField, sortDirection, direction, cursor, filtered, includeAll))
                                assertPlaceholdersMatch(statements.page())
                                assertPlaceholdersMatch(statements.count())
                                cursor?.let { assertPlaceholdersMatch(statements.count(statements.cursorPredicate(it, before = true))) }
                            }
                        }
                    }
                }
            }
        }
    }

    /** 指定的參與者清單為空時不會有任何列，也不綁定參與者。 */
    @Test
    fun `an empty participant list matches nothing`() {
        val statement = HistoryListStatements(
            query = SqliteHistoryQuery(
                playerId = null,
                includeAll = true,
                sortField = SqliteHistorySortField.ENDED_AT,
                sortDirection = SqliteHistorySortDirection.ASC,
                participantIds = emptySet(),
            ),
        ).page()

        assertTrue("1 = 0" in statement.sql)
        assertEquals(emptyList(), statement.arguments)
    }

    /** 頁面大小超出範圍、查看自己的紀錄卻沒有玩家，以及游標的 null 標記與排序值不一致時都拒絕。 */
    @Test
    fun `invalid queries are refused`() {
        val base = SqliteHistoryQuery(
            playerId = MATCH_ID,
            includeAll = false,
            sortField = SqliteHistorySortField.DURATION,
            sortDirection = SqliteHistorySortDirection.ASC,
        )

        assertFailsWith<IllegalArgumentException> { HistoryListStatements(base.copy(pageSize = 0)) }
        assertFailsWith<IllegalArgumentException> { HistoryListStatements(base.copy(pageSize = 51)) }
        assertFailsWith<IllegalStateException> { HistoryListStatements(base.copy(playerId = null)) }
        assertFailsWith<IllegalArgumentException> {
            HistoryListStatements(base.copy(cursor = SqliteHistoryCursor(sortValue = 3L, matchId = MATCH_ID, nullBucket = true))).page()
        }
    }

    /** 摘要頁綁定排除的對局與游標，頁面大小限制在 1 至 100，並多取一列。 */
    @Test
    fun `the summary page binds its values and clamps the limit`() {
        val statement = historySummaryPageStatement(
            limit = 500,
            cursor = HistorySummaryCursor(endedAtEpochMillis = 9L, matchId = hostile("cursor")),
            excludedMatchIds = setOf(hostile("excluded")),
        )

        assertFalse(HOSTILE_MARKER in statement.sql, statement.sql)
        assertPlaceholdersMatch(statement)
        assertEquals(
            expected = listOf(
                SqlArgument.Text(hostile("excluded")),
                SqlArgument.Integer(9L),
                SqlArgument.Integer(9L),
                SqlArgument.Text(hostile("cursor")),
            ),
            actual = statement.arguments,
        )
        assertTrue(statement.sql.endsWith("LIMIT 101"), statement.sql)
        assertTrue(historySummaryPageStatement(limit = 0, cursor = null, excludedMatchIds = emptySet()).sql.endsWith("LIMIT 2"))
    }

    /**
     * 確認 SQL 中佔位符的數量等於參數的數量。固定的 SQL 片段不含問號，所以每個問號都是佔位符。
     *
     * @param statement 要檢查的查詢。
     */
    private fun assertPlaceholdersMatch(statement: SqlStatement) {
        assertEquals(statement.arguments.size, statement.sql.count { it == '?' }, statement.sql)
    }

    /**
     * 建立一組帶有全部或沒有篩選條件的查詢。
     *
     * @param sortField 排序欄位。
     * @param sortDirection 排序方向。
     * @param direction 翻頁方向。
     * @param cursor 游標。
     * @param filtered 是否帶上每一種篩選條件。
     * @param includeAll 是否查看全部紀錄。
     * @return 查詢。
     */
    private fun query(
        sortField: SqliteHistorySortField,
        sortDirection: SqliteHistorySortDirection,
        direction: SqliteHistoryPageDirection,
        cursor: SqliteHistoryCursor?,
        filtered: Boolean,
        includeAll: Boolean,
    ): SqliteHistoryQuery {
        val unfiltered = SqliteHistoryQuery(
            playerId = MATCH_ID,
            includeAll = includeAll,
            sortField = sortField,
            sortDirection = sortDirection,
            cursor = cursor,
            direction = direction,
        )
        if (!filtered) return unfiltered
        return unfiltered.copy(
            ruleId = "example:rule",
            outcome = SqliteHistoryOutcomeFilter.entries.first(),
            aiFilter = SqliteHistoryAiFilter.entries.last(),
            integrityFilter = SqliteHistoryIntegrityFilter.entries.last(),
            endedAtLowerInclusive = 1L,
            endedAtUpperExclusive = 2L,
            minimumRank = 1,
            maximumRank = 4,
            excludedMatchIds = setOf(MATCH_ID, OTHER_MATCH_ID),
            matchId = MATCH_ID,
            participantIds = setOf(MATCH_ID, OTHER_MATCH_ID),
        )
    }

    /**
     * 帶有 SQL 字串結尾與註解符號的外部值。
     *
     * @param name 區分各欄位的名稱。
     * @return 含 [HOSTILE_MARKER] 的字串。
     */
    private fun hostile(name: String): String = "$name' OR 1=1; -- $HOSTILE_MARKER"

    private companion object {
        /** 只出現在外部值裡的記號；出現在 SQL 裡表示外部值被寫進了 SQL。 */
        const val HOSTILE_MARKER = "hostile-marker"

        /** 測試用的對局識別字串。 */
        const val MATCH_ID = "00000000-0000-4000-8000-000000000001"

        /** 另一個測試用的對局識別字串。 */
        const val OTHER_MATCH_ID = "00000000-0000-4000-8000-000000000002"
    }
}
