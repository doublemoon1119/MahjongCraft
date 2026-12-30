package com.doublemoon1119.mahjongcraft.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsItemTotal
import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證依累計對局數據判定的進度條件。 */
class PlayerStatisticsConditionTest {
    private val totals = listOf(
        totals("test:four", patterns = mapOf("test:a" to 60, "test:b" to 10), items = mapOf("test:item" to 4L)),
        totals("test:three", patterns = mapOf("test:a" to 30), items = emptyMap()),
        totals("test:other", patterns = mapOf("test:a" to 1_000), items = mapOf("test:item" to 1_000L)),
    )

    /** 指定的規則與條目一起合計，剛好達到門檻時成立，其他規則不列入。 */
    @Test
    fun `patterns of the named rules are added up`() {
        assertTrue(condition(patterns = setOf("test:a", "test:b"), atLeast = 100).matches(totals))
        assertFalse(condition(patterns = setOf("test:a", "test:b"), atLeast = 101).matches(totals))
        assertFalse(condition(patterns = setOf("test:a"), atLeast = 1).matches(emptyList()))
    }

    /** 統計項目取合計值，沒有資料的規則視為 0。 */
    @Test
    fun `items use their total`() {
        assertTrue(condition(items = setOf("test:item"), atLeast = 4).matches(totals))
        assertFalse(condition(items = setOf("test:item"), atLeast = 5).matches(totals))
    }

    /** 共同次數與名次可以各自使用，也可以一起合計。 */
    @Test
    fun `counts and ranks are added up`() {
        assertTrue(condition(counts = setOf(PlayerStatisticsCount.MATCHES), atLeast = 10).matches(totals))
        assertFalse(condition(counts = setOf(PlayerStatisticsCount.MATCHES), atLeast = 11).matches(totals))
        assertTrue(condition(ranks = setOf(1), atLeast = 4).matches(totals))
        assertFalse(condition(ranks = setOf(1), atLeast = 5).matches(totals))
        assertTrue(condition(ranks = setOf(1, 2), atLeast = 10).matches(totals))
        assertFalse(condition(ranks = setOf(4), atLeast = 1).matches(totals))
        assertTrue(condition(counts = setOf(PlayerStatisticsCount.WON_ROUNDS, PlayerStatisticsCount.DEALT_IN_ROUNDS), atLeast = 28).matches(totals))
    }

    /** 名稱對應到各自的次數，沒有的名稱拒絕載入。 */
    @Test
    fun `every count reads its own number`() {
        val rule = totals.first()

        assertEquals(
            expected = mapOf("matches" to 5, "rounds" to 40, "won_rounds" to 9, "self_drawn_rounds" to 4, "dealt_in_rounds" to 5),
            actual = PlayerStatisticsCount.entries.associate { it.serializedName to PlayerStatisticsCount.of(it.serializedName).read(rule) },
        )
        assertFailsWith<IllegalArgumentException> { PlayerStatisticsCount.of("draws") }
    }

    /** 沒有規則、沒有任何次數、ID 格式錯誤或門檻不是正數時拒絕建立。 */
    @Test
    fun `incomplete conditions are rejected`() {
        assertFailsWith<IllegalArgumentException> { condition(rules = emptySet(), patterns = setOf("test:a"), atLeast = 1) }
        assertFailsWith<IllegalArgumentException> { condition(atLeast = 1) }
        assertFailsWith<IllegalArgumentException> { condition(patterns = setOf("no namespace"), atLeast = 1) }
        assertFailsWith<IllegalArgumentException> { condition(patterns = setOf("test:a"), atLeast = 0) }
        assertFailsWith<IllegalArgumentException> { condition(ranks = setOf(0), atLeast = 1) }
    }

    /**
     * 建立條件。
     *
     * @param rules 規則。
     * @param counts 共同次數。
     * @param ranks 最終名次。
     * @param patterns 和牌條目。
     * @param items 統計項目。
     * @param atLeast 門檻。
     * @return 條件。
     */
    private fun condition(
        rules: Set<String> = setOf("test:four", "test:three"),
        counts: Set<PlayerStatisticsCount> = emptySet(),
        ranks: Set<Int> = emptySet(),
        patterns: Set<String> = emptySet(),
        items: Set<String> = emptySet(),
        atLeast: Int,
    ) = PlayerStatisticsCondition(ruleModuleIds = rules, counts = counts, ranks = ranks, patternIds = patterns, itemIds = items, atLeast = atLeast)

    /**
     * 建立一個規則的累計，每個規則打了五場。
     *
     * @param ruleModuleId 規則。
     * @param patterns 和牌條目的次數。
     * @param items 統計項目的合計。
     * @return 累計。
     */
    private fun totals(ruleModuleId: String, patterns: Map<String, Int>, items: Map<String, Long>) = PlayerStatisticsTotals.create(
        playerId = Uuid.random(),
        ruleModuleId = ruleModuleId,
        roundCount = 40,
        wonRoundCount = 9,
        selfDrawnRoundCount = 4,
        dealtInRoundCount = 5,
        matchCountByRank = mapOf(1 to 2, 2 to 3),
        patternCounts = patterns,
        items = items.mapValues { (_, total) -> PlayerStatisticsItemTotal.create(total = total, base = total) },
    )
}
