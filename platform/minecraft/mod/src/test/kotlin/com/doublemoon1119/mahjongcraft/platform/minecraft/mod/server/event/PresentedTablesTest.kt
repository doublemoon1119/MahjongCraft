package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** [PresentedTables] 只移除確切擷取的、或確切那一場的呈現結果。 */
class PresentedTablesTest {
    /** 測試使用的場地。 */
    private val venueId = Uuid.random()

    /** 以參照比較移除：內容相等的替換、擷取時沒有的情況都不移除，擷取的那一份才移除。 */
    @Test
    fun `removeIfSame only removes the captured instance`() {
        val tables = PresentedTables()
        val captured = presented(matchId = Uuid.random())
        val equalReplacement = captured.copy()
        tables[venueId] = equalReplacement

        tables.removeIfSame(venueId, captured)
        assertSame(equalReplacement, tables[venueId])

        tables[venueId] = captured
        tables.removeIfSame(Uuid.random(), captured)
        assertSame(captured, tables[venueId])
        tables.removeIfSame(venueId, captured)
        assertNull(tables[venueId])
    }

    /** 只移除屬於那一場的呈現結果。 */
    @Test
    fun `removeMatch only removes that match`() {
        val tables = PresentedTables()
        val abortedMatch = Uuid.random()
        val next = presented(matchId = Uuid.random())
        tables[venueId] = next

        tables.removeMatch(venueId, abortedMatch)
        assertSame(next, tables[venueId])
        tables.removeMatch(venueId, next.matchId)
        assertNull(tables[venueId])
    }

    /** 換場時丟棄別場的呈現結果，同一場的保留。 */
    @Test
    fun `keepMatch discards other matches`() {
        val tables = PresentedTables()
        val current = presented(matchId = Uuid.random())
        tables[venueId] = current

        tables.keepMatch(venueId, current.matchId)
        assertSame(current, tables[venueId])
        tables.keepMatch(venueId, Uuid.random())
        assertNull(tables[venueId])
    }

    /** 只更新已存在的呈現結果。 */
    @Test
    fun `update only touches an existing entry`() {
        val tables = PresentedTables()
        val first = presented(matchId = Uuid.random())
        val second = presented(matchId = first.matchId)

        tables.update(venueId) { second }
        assertNull(tables[venueId])
        tables[venueId] = first
        tables.update(venueId) { second }
        assertSame(second, tables[venueId])
    }

    /**
     * 建立一份已呈現的桌況。
     *
     * @param matchId 呈現所屬的場次。
     * @return 沒有擺放的已呈現桌況。
     */
    private fun presented(matchId: Uuid) = PresentedTable(
        matchId = matchId,
        openingGeneration = 0L,
        tableState = FakeTableStateFactory.create(config = RiichiRuleConfig()),
        arrangement = null,
    )
}
