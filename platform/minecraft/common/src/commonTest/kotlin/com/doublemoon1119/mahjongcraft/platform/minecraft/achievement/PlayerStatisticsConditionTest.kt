package com.doublemoon1119.mahjongcraft.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsItemTotal
import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import kotlin.test.Test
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

    /** 沒有規則、沒有條目與項目、ID 格式錯誤或門檻不是正數時拒絕建立。 */
    @Test
    fun `incomplete conditions are rejected`() {
        assertFailsWith<IllegalArgumentException> { condition(rules = emptySet(), patterns = setOf("test:a"), atLeast = 1) }
        assertFailsWith<IllegalArgumentException> { condition(atLeast = 1) }
        assertFailsWith<IllegalArgumentException> { condition(patterns = setOf("no namespace"), atLeast = 1) }
        assertFailsWith<IllegalArgumentException> { condition(patterns = setOf("test:a"), atLeast = 0) }
    }

    /**
     * 建立條件。
     *
     * @param rules 規則。
     * @param patterns 和牌條目。
     * @param items 統計項目。
     * @param atLeast 門檻。
     * @return 條件。
     */
    private fun condition(
        rules: Set<String> = setOf("test:four", "test:three"),
        patterns: Set<String> = emptySet(),
        items: Set<String> = emptySet(),
        atLeast: Int,
    ) = PlayerStatisticsCondition(ruleModuleIds = rules, patternIds = patterns, itemIds = items, atLeast = atLeast)

    /**
     * 建立一個規則的累計。
     *
     * @param ruleModuleId 規則。
     * @param patterns 和牌條目的次數。
     * @param items 統計項目的合計。
     * @return 累計。
     */
    private fun totals(ruleModuleId: String, patterns: Map<String, Int>, items: Map<String, Long>) = PlayerStatisticsTotals.create(
        playerId = Uuid.random(),
        ruleModuleId = ruleModuleId,
        roundCount = 0,
        wonRoundCount = 0,
        selfDrawnRoundCount = 0,
        dealtInRoundCount = 0,
        matchCountByRank = emptyMap(),
        patternCounts = patterns,
        items = items.mapValues { (_, total) -> PlayerStatisticsItemTotal.create(total = total, base = total) },
    )
}
