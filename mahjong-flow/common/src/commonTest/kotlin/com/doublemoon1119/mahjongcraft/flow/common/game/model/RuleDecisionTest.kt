package com.doublemoon1119.mahjongcraft.flow.common.game.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 規則選擇受控輸入、提交與預設決策測試。 */
class RuleDecisionTest {
    /** 單選預設提交固定選擇第一個合法選項。 */
    @Test
    fun `single choice default is deterministic`() {
        val spec = RuleDecisionInputSpec.SingleChoice(listOf("example:first", "example:second"))

        assertEquals(RuleDecisionSubmission.Choice("example:first"), spec.defaultSubmission())
    }

    /** 選項與步驟 ID 必須是完整合法的 namespaced ID。 */
    @Test
    fun `malformed namespaced ids are rejected`() {
        assertFailsWith<IllegalArgumentException> {
            RuleDecisionInputSpec.SingleChoice(listOf("example:first", "Example:Second"))
        }
        assertFailsWith<IllegalArgumentException> {
            PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "example:bad step",
                    stepIndex = 0,
                    inputSpecsByPlayerId = emptyMap(),
                ),
                timing = RuleDecisionTiming.ROUND_START,
            )
        }
    }

    /** 選牌預設提交依 Uuid 穩定排序並只選最少張數。 */
    @Test
    fun `tile selection default is deterministic`() {
        val ids = listOf("d", "b", "a", "c").map { last -> Uuid.parse("00000000-0000-0000-0000-00000000000$last") }
        val spec = RuleDecisionInputSpec.TileSelection(ids.toSet(), minCount = 3, maxCount = 3)
        val expected = setOf(ids[2], ids[1], ids[3])

        assertEquals(RuleDecisionSubmission.Tiles(expected), spec.defaultSubmission())
    }

    /** 有組別限制時只接受同組的牌，預設提交也從同一組裡選。 */
    @Test
    fun `grouped tile selection keeps to one group`() {
        val ids = listOf("a", "b", "c", "d").map { last -> Uuid.parse("00000000-0000-0000-0000-00000000000$last") }
        val spec = RuleDecisionInputSpec.TileSelection(
            eligibleTileIds = ids.toSet(),
            minCount = 2,
            maxCount = 2,
            groupByTileId = mapOf(ids[0] to "m", ids[1] to "p", ids[2] to "p", ids[3] to "m"),
        )

        assertFalse(spec.accepts(RuleDecisionSubmission.Tiles(setOf(ids[0], ids[1]))))
        assertTrue(spec.accepts(RuleDecisionSubmission.Tiles(setOf(ids[0], ids[3]))))
        assertEquals(RuleDecisionSubmission.Tiles(setOf(ids[0], ids[3])), spec.defaultSubmission())
        assertTrue(spec.accepts(spec.defaultSubmission()))
    }

    /** 核心結構驗證拒絕未知選項、錯誤數量與非本人合法牌。 */
    @Test
    fun `controlled specs reject malformed submissions`() {
        val eligible = setOf(Uuid.random(), Uuid.random(), Uuid.random())
        val choice = RuleDecisionInputSpec.SingleChoice(listOf("example:one"))
        val tiles = RuleDecisionInputSpec.TileSelection(eligible, minCount = 2, maxCount = 2)

        assertFalse(choice.accepts(RuleDecisionSubmission.Choice("example:unknown")))
        assertFalse(tiles.accepts(RuleDecisionSubmission.Tiles(setOf(eligible.first()))))
        assertFalse(tiles.accepts(RuleDecisionSubmission.Tiles(setOf(eligible.first(), Uuid.random()))))
        assertTrue(tiles.accepts(RuleDecisionSubmission.Tiles(eligible.take(2).toSet())))
    }

    /** Pending state 只在每位參與者都有一筆提交後完成。 */
    @Test
    fun `pending step completes after every participant submits`() {
        val first = Uuid.random()
        val second = Uuid.random()
        val spec = RuleDecisionInputSpec.Confirmation
        val pending = PendingRuleDecision.open(
            step = RuleDecisionStep(
                stepId = "example:confirm",
                stepIndex = 0,
                inputSpecsByPlayerId = mapOf(first to spec, second to spec),
            ),
            timing = RuleDecisionTiming.ROUND_START,
        )

        assertFalse(pending.isComplete)
        assertFalse(pending.copy(submissionsByPlayerId = mapOf(first to RuleDecisionSubmission.Confirmed)).isComplete)
        assertTrue(
            actual = pending.copy(
                submissionsByPlayerId = mapOf(
                    first to RuleDecisionSubmission.Confirmed,
                    second to RuleDecisionSubmission.Confirmed,
                ),
            ).isComplete,
        )
    }
}
