package com.doublemoon1119.mahjongcraft.flow.common.game.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** 驗證規則選擇時間點的名稱與查詢。 */
class RuleDecisionTimingTest {
    /** 名稱寫進存檔與牌譜，不能改變。 */
    @Test
    fun `names stay the same`() {
        assertEquals(
            expected = listOf("ROUND_START", "DRAW_FOLLOW_UP", "BEFORE_DRAW", "BEFORE_EXHAUSTIVE_DRAW", "WIN_CONTINUES", "ROUND_END"),
            actual = RuleDecisionTiming.entries.map { it.name },
        )
    }

    /** 依名稱查到的是同一個實例，可以當集合與 Map 的鍵；不認得的名稱查不到。 */
    @Test
    fun `a timing is found by its name`() {
        RuleDecisionTiming.entries.forEach { assertSame(it, RuleDecisionTiming.find(it.name)) }
        assertEquals(RuleDecisionTiming.entries.size, RuleDecisionTiming.entries.toSet().size)
        assertNull(RuleDecisionTiming.find("UNKNOWN"))
        assertNull(RuleDecisionTiming.find("round_start"))
    }
}
