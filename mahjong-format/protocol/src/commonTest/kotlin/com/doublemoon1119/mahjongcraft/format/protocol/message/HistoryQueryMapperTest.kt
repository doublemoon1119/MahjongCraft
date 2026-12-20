package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryAiFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryIntegrityFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryMatchDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryMatchSummary
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryOutcomeFilter
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryPageDirection
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryParticipantSummary
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryCursor
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryErrorCode
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryFilters
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryScope
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryRankRange
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryResultSummary
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryRoundSummary
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistorySortDirection
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistorySortField
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistorySortValue
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

/** 歷史查詢網路格式與查詢資料之間的轉換。 */
class HistoryQueryMapperTest {
    /** 每個列舉值都轉成同名的查詢值；壓力測試範圍和全部範圍的查詢語意相同。 */
    @Test
    fun `every enum value maps to the query value of the same name`() {
        assertEquals(
            expected = listOf(HistoryQueryScope.OWN, HistoryQueryScope.ALL, HistoryQueryScope.ALL),
            actual = HistoryQueryScopeDto.entries.map { it.toDomain() },
        )
        assertEquals(HistorySortField.entries.map { it.name }, HistorySortFieldDto.entries.map { it.toDomain().name })
        assertEquals(HistorySortDirection.entries.map { it.name }, HistorySortDirectionDto.entries.map { it.toDomain().name })
        assertEquals(HistoryPageDirection.entries.map { it.name }, HistoryPageDirectionDto.entries.map { it.toDomain().name })
        assertEquals(HistoryAiFilter.entries.map { it.name }, HistoryAiFilterDto.entries.map { it.toDomain().name })
        HistoryOutcomeFilter.entries.forEach { assertEquals(it, it.toDto().toDomain()) }
        HistoryIntegrityFilter.entries.forEach { assertEquals(it, it.toDto().toDomain()) }
        assertEquals(HistoryQueryErrorCode.entries.map { it.name }, HistoryQueryErrorCode.entries.map { it.toDto().name })
    }

    /** 名次範圍只給一端時保留另一端為空；兩端都沒給時不篩名次。 */
    @Test
    fun `rank filter keeps each given bound`() {
        assertNull(HistoryQueryFiltersDto.NONE.toDomain().ownRank)
        assertEquals(HistoryRankRange(minimum = 2), HistoryQueryFiltersDto.NONE.copy(ownRankMin = 2).toDomain().ownRank)
        assertEquals(HistoryRankRange(maximum = 3), HistoryQueryFiltersDto.NONE.copy(ownRankMax = 3).toDomain().ownRank)
        assertEquals(HistoryRankRange(1, 4), HistoryQueryFiltersDto.NONE.copy(ownRankMin = 1, ownRankMax = 4).toDomain().ownRank)
    }

    /** 玩家名稱與對局識別碼去掉前後空白，空白字串視為沒有篩選；對局識別碼轉成標準寫法。 */
    @Test
    fun `text filters are trimmed and the match id is normalized`() {
        val matchId = Uuid.random()
        val filters = HistoryQueryFiltersDto.NONE.copy(playerName = "  Steve ", matchId = " ${matchId.toString().uppercase()} ").toDomain()

        assertEquals("Steve", filters.playerName)
        assertEquals(matchId.toString(), filters.matchId)
        assertNull(HistoryQueryFiltersDto.NONE.copy(playerName = "   ", matchId = " ").toDomain().playerName)
        assertNull(HistoryQueryFiltersDto.NONE.copy(matchId = " ").toDomain().matchId)
        assertFailsWith<IllegalArgumentException> { HistoryQueryFiltersDto.NONE.copy(matchId = "not-a-uuid").toDomain() }
    }

    /** 清單請求的每個欄位都轉進查詢請求，翻頁標記交給呼叫端提供的解碼方式。 */
    @Test
    fun `list request maps every field and decodes its cursor through the caller`() {
        val cursor = cursor(HistorySortValue(5L, nullBucket = false), HistoryQueryFilters())
        val request = HistoryListRequestDto(
            requestId = "request-1",
            scope = HistoryQueryScopeDto.OWN,
            sortField = HistorySortFieldDto.DURATION,
            sortDirection = HistorySortDirectionDto.ASC,
            filters = HistoryQueryFiltersDto.NONE.copy(
                ruleId = "mahjongcraft:riichi",
                outcome = HistoryOutcomeFilterDto.INTERRUPTED,
                integrity = HistoryIntegrityFilterDto.INCOMPLETE,
                ai = HistoryAiFilterDto.CONTAINS_AI,
                endedAtFromEpochMillis = 10L,
                endedAtBeforeEpochMillis = 20L,
            ),
            pageSize = 20,
            cursor = "token",
            direction = HistoryPageDirectionDto.BEFORE,
        )
        var decodedToken: String? = null

        val domain = request.toDomain { token ->
            decodedToken = token
            cursor
        }

        assertEquals("token", decodedToken)
        assertEquals(HistoryQueryScope.OWN, domain.scope)
        assertEquals(HistorySortField.DURATION, domain.sortField)
        assertEquals(HistorySortDirection.ASC, domain.sortDirection)
        assertEquals(20, domain.pageSize)
        assertEquals(cursor, domain.cursor)
        assertEquals(HistoryPageDirection.BEFORE, domain.direction)
        assertEquals(
            expected = HistoryQueryFilters(
                ruleId = "mahjongcraft:riichi",
                outcome = HistoryOutcomeFilter.INTERRUPTED,
                integrity = HistoryIntegrityFilter.INCOMPLETE,
                ai = HistoryAiFilter.CONTAINS_AI,
                endedAtFromEpochMillis = 10L,
                endedAtBeforeEpochMillis = 20L,
            ),
            actual = domain.filters,
        )
    }

    /** 翻頁標記經過網路文字往返後完全相同，包括每種排序、範圍、篩選與沒有排序值的情況。 */
    @Test
    fun `cursor round trips through its network text`() {
        val json = bundledNetworkJson()
        val fullFilters = HistoryQueryFilters(
            ruleId = "mahjongcraft:taiwan",
            outcome = HistoryOutcomeFilter.COMPLETED,
            integrity = HistoryIntegrityFilter.COMPLETE,
            ai = HistoryAiFilter.NO_AI,
            endedAtFromEpochMillis = 1L,
            endedAtBeforeEpochMillis = 2L,
            ownRank = HistoryRankRange(1, 2),
            playerName = "Alex",
            matchId = Uuid.random().toString(),
        )
        val cursors = HistorySortField.entries.flatMap { field ->
            HistorySortDirection.entries.flatMap { direction ->
                HistoryQueryScope.entries.map { scope ->
                    cursor(HistorySortValue(7L, nullBucket = false), fullFilters).copy(scope = scope, sortField = field, sortDirection = direction)
                }
            }
        } + cursor(HistorySortValue(null, nullBucket = true), HistoryQueryFilters()) +
            cursor(HistorySortValue(1L, nullBucket = false), HistoryQueryFilters(ai = HistoryAiFilter.CONTAINS_AI))

        cursors.forEach { assertEquals(it, it.encode(json).decodeHistoryCursor(json)) }
    }

    /** 翻頁標記的排序值與空值分組不一致時不接受。 */
    @Test
    fun `cursor with a sort value in the null bucket is refused`() {
        val dto = cursor(HistorySortValue(3L, nullBucket = false), HistoryQueryFilters()).toDto().copy(nullBucket = true)

        assertFailsWith<IllegalArgumentException> { dto.toDomain() }
    }

    /** 對局摘要與明細的每個欄位都轉進網路格式，可空欄位保持為空。 */
    @Test
    fun `match summary and detail map every field`() {
        val matchId = Uuid.random()
        val playerId = Uuid.random()
        val aiId = Uuid.random()
        val summary = HistoryMatchSummary(
            matchId = matchId,
            ruleId = "mahjongcraft:riichi",
            startedAtEpochMillis = 100L,
            endedAtEpochMillis = 200L,
            duration = 3.minutes,
            outcome = HistoryOutcomeFilter.COMPLETED,
            integrity = HistoryIntegrityFilter.INCOMPLETE,
            integrityDiagnostic = "missing round",
            resultsAvailable = true,
            participants = listOf(HistoryParticipantSummary(0, playerId, null), HistoryParticipantSummary(1, aiId, "mahjongcraft:basic")),
            roundCount = 4,
            results = listOf(HistoryResultSummary(playerId, 30000, 1), HistoryResultSummary(aiId, null, null)),
        )
        val detail = HistoryMatchDetail(summary, listOf(HistoryRoundSummary(1, 110L, 150L), HistoryRoundSummary(2, null, null)))

        val dto = detail.toDto()

        assertEquals(
            expected = HistoryMatchSummaryDto(
                matchId = matchId.toString(),
                ruleId = "mahjongcraft:riichi",
                startedAtEpochMillis = 100L,
                endedAtEpochMillis = 200L,
                outcome = HistoryOutcomeFilterDto.COMPLETED,
                integrity = HistoryIntegrityFilterDto.INCOMPLETE,
                integrityDiagnostic = "missing round",
                duration = 3.minutes,
                participants = listOf(
                    HistoryParticipantSummaryDto(0, playerId.toString(), aiStrategyId = null),
                    HistoryParticipantSummaryDto(1, aiId.toString(), aiStrategyId = "mahjongcraft:basic"),
                ),
                roundCount = 4,
                resultsAvailable = true,
                results = listOf(HistoryResultSummaryDto(playerId.toString(), 30000, 1), HistoryResultSummaryDto(aiId.toString(), null, null)),
            ),
            actual = dto.summary,
        )
        assertEquals(listOf(HistoryRoundSummaryDto(1, 110L, 150L), HistoryRoundSummaryDto(2, null, null)), dto.rounds)
        assertNull(summary.copy(outcome = null).toDto().outcome)
    }

    private fun cursor(sortValue: HistorySortValue, filters: HistoryQueryFilters) = HistoryQueryCursor(
        sortValue = sortValue,
        matchId = Uuid.random(),
        scope = HistoryQueryScope.ALL,
        sortField = HistorySortField.ENDED_AT,
        sortDirection = HistorySortDirection.DESC,
        filters = filters,
    )
}
