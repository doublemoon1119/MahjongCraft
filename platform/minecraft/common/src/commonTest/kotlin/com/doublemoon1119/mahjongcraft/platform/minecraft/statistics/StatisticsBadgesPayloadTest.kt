package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證徽章的排列順序與釘選要求的限制。 */
class StatisticsBadgesPayloadTest {
    /** 規則的徽章在不分規則的之前，兩邊各自以挑戰優先、再由最近取得的開始排列。 */
    @Test
    fun `badges of the rule come first`() {
        val badges = listOf(
            badge("general_goal", StatisticsBadgeKind.GOAL, isRuleSpecific = false, earnedAt = 9L),
            badge("general_challenge", StatisticsBadgeKind.CHALLENGE, isRuleSpecific = false, earnedAt = 8L),
            badge("rule_goal", StatisticsBadgeKind.GOAL, isRuleSpecific = true, earnedAt = 7L),
            badge("rule_unknown", StatisticsBadgeKind.CHALLENGE, isRuleSpecific = true, earnedAt = null),
            badge("rule_old", StatisticsBadgeKind.CHALLENGE, isRuleSpecific = true, earnedAt = 1L),
            badge("rule_new", StatisticsBadgeKind.CHALLENGE, isRuleSpecific = true, earnedAt = 2L),
        )

        assertEquals(
            expected = listOf("rule_new", "rule_old", "rule_unknown", "rule_goal", "general_challenge", "general_goal"),
            actual = StatisticsBadgesPayload.arrange(badges, pinnedIds = emptyList()).map { it.id },
        )
    }

    /** 釘選的徽章依釘選的順序排在最前面，沒有取得或屬於其他規則的略過。 */
    @Test
    fun `pinned badges lead in their own order`() {
        val badges = listOf("a", "b", "c").map { badge(it, StatisticsBadgeKind.CHALLENGE, isRuleSpecific = true, earnedAt = 1L) }

        assertEquals(listOf("c", "b", "a"), StatisticsBadgesPayload.arrange(badges, pinnedIds = listOf("c", "other", "b")).map { it.id })
    }

    /** 內容過長的徽章略過，不影響其他徽章；數量也有上限。 */
    @Test
    fun `oversized badges are left out`() {
        val small = badge("small", StatisticsBadgeKind.GOAL, isRuleSpecific = true, earnedAt = 1L)
        val oversized = small.copy(id = "oversized", icon = "x".repeat(StatisticsBadgesPayload.MAX_BADGE_BYTES))

        assertEquals(listOf(small), StatisticsBadgesPayload.limit(listOf(oversized, small)))
        assertEquals(StatisticsBadgesPayload.MAX_BADGES, StatisticsBadgesPayload.limit(List(StatisticsBadgesPayload.MAX_BADGES + 1) { small }).size)
    }

    /** 重複、空白、過長或過多的釘選都拒絕。 */
    @Test
    fun `pin requests are bounded`() {
        fun isValid(ids: List<String>) = StatisticsBadgePinsRequest(requestId = "test", pinnedIds = ids).isValid()

        assertTrue(isValid(emptyList()))
        assertTrue(isValid(List(StatisticsBadgesPayload.MAX_PINNED) { "test:$it" }))
        assertFalse(isValid(List(StatisticsBadgesPayload.MAX_PINNED + 1) { "test:$it" }))
        assertFalse(isValid(listOf("test:a", "test:a")))
        assertFalse(isValid(listOf(" ")))
        assertFalse(isValid(listOf("a".repeat(StatisticsBadgesPayload.MAX_ID_LENGTH + 1))))
    }

    /**
     * 建立徽章。
     *
     * @param id 識別碼。
     * @param kind 種類。
     * @param isRuleSpecific 是否屬於查詢的規則。
     * @param earnedAt 取得時間。
     * @return 沒有顯示內容的徽章。
     */
    private fun badge(id: String, kind: StatisticsBadgeKind, isRuleSpecific: Boolean, earnedAt: Long?) = StatisticsBadge(
        id = id,
        kind = kind,
        isRuleSpecific = isRuleSpecific,
        title = "",
        description = "",
        icon = "",
        earnedAtEpochMillis = earnedAt,
    )
}
