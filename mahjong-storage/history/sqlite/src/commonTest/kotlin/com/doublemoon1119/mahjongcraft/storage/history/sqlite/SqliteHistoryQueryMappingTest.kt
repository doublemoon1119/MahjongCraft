package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryAiFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryIntegrityFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryListRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryOutcomeFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryPageDirection
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryAccess
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryFilters
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryRankRange
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistorySortDirection
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistorySortField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 玩家提出的歷史清單條件，原樣轉成資料庫查詢條件。 */
class SqliteHistoryQueryMappingTest {
    /** 提出查詢的玩家。 */
    private val access = HistoryQueryAccess(Uuid.random(), isAdministrator = false)

    /** 排序、方向與每一種篩選都對應到同名的資料庫條件。 */
    @Test
    fun `every sort and filter choice reaches the database query`() {
        HistorySortField.entries.forEach { assertEquals(it.name, HistoryListRequest(sortField = it).toSqliteQuery(access, emptySet()).sortField.name) }
        HistorySortDirection.entries.forEach { assertEquals(it.name, HistoryListRequest(sortDirection = it).toSqliteQuery(access, emptySet()).sortDirection.name) }
        HistoryPageDirection.entries.forEach { assertEquals(it.name, HistoryListRequest(direction = it).toSqliteQuery(access, emptySet()).direction.name) }
        HistoryAiFilter.entries.forEach { assertEquals(it.name, query(HistoryQueryFilters(ai = it)).aiFilter?.name) }
        HistoryIntegrityFilter.entries.forEach { assertEquals(it.name, query(HistoryQueryFilters(integrity = it)).integrityFilter?.name) }
        assertEquals(SqliteHistoryOutcomeFilter.NORMAL_COMPLETED, query(HistoryQueryFilters(outcome = HistoryOutcomeFilter.COMPLETED)).outcome)
        assertEquals(SqliteHistoryOutcomeFilter.INTERRUPTED, query(HistoryQueryFilters(outcome = HistoryOutcomeFilter.INTERRUPTED)).outcome)
    }

    /** 沒有指定的篩選不限制結果。 */
    @Test
    fun `an unset filter does not restrict the query`() {
        val query = query(HistoryQueryFilters())

        assertEquals(listOf(null, null, null), listOf(query.outcome, query.aiFilter, query.integrityFilter))
        assertEquals(listOf(null, null), listOf(query.minimumRank, query.maximumRank))
        assertNull(query.matchId)
    }

    /** 名次範圍、時間範圍與排除的場次一起送到資料庫。 */
    @Test
    fun `ranges and excluded matches reach the database query`() {
        val query = HistoryListRequest(
            filters = HistoryQueryFilters(endedAtFromEpochMillis = 1L, endedAtBeforeEpochMillis = 2L, ownRank = HistoryRankRange(minimum = 1, maximum = 3)),
        ).toSqliteQuery(access, excluded = setOf("active"))

        assertEquals(listOf<Long?>(1L, 2L), listOf(query.endedAtLowerInclusive, query.endedAtUpperExclusive))
        assertEquals(listOf<Int?>(1, 3), listOf(query.minimumRank, query.maximumRank))
        assertEquals(setOf("active"), query.excludedMatchIds)
        assertEquals(access.principalId.toString(), query.playerId)
        assertFalse(query.includeAll)
    }

    /**
     * 只帶篩選條件的查詢。
     *
     * @param filters 篩選條件。
     * @return 資料庫查詢條件。
     */
    private fun query(filters: HistoryQueryFilters): SqliteHistoryQuery = HistoryListRequest(filters = filters).toSqliteQuery(access, emptySet())
}
