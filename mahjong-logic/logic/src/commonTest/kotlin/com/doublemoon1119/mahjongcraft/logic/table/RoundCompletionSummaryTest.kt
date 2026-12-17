package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** [RoundCompletionSummary] 對強制結束本局與指定連莊次數的檢查。 */
class RoundCompletionSummaryTest {
    private val state = FakeTableStateFactory.create()
    private val scores = state.players.associate { it.id to it.score }

    /** 強制結束的摘要使用固定的 outcome ID、沒有得利者與責任玩家，可以指定範圍內的連莊次數。 */
    @Test
    fun `forced round end summaries use the fixed outcome and may override the combo`() {
        val summary = forced(nextComboCountOverride = 0)

        assertEquals(RoundConclusion.ForcedEnd.OUTCOME_ID, summary.outcomeId)
        assertEquals(TableState.MAX_COMBO_COUNT, forced(nextComboCountOverride = TableState.MAX_COMBO_COUNT).nextComboCountOverride)
        assertFailsWith<IllegalArgumentException> { forced(nextComboCountOverride = -1) }
        assertFailsWith<IllegalArgumentException> { forced(nextComboCountOverride = TableState.MAX_COMBO_COUNT + 1) }
        assertFailsWith<IllegalArgumentException> { forced(outcomeId = "test:other") }
        assertFailsWith<IllegalArgumentException> { forced(beneficiaryPlayerIds = setOf(state.players.first().id)) }
        assertFailsWith<IllegalArgumentException> { forced(responsiblePlayerIds = setOf(state.players.first().id)) }
    }

    /** 只有強制結束可以指定下一局的連莊次數。 */
    @Test
    fun `only forced round ends may override the combo`() {
        RoundCompletionClassification.entries.filter { it != RoundCompletionClassification.FORCED_END }.forEach { classification ->
            assertFailsWith<IllegalArgumentException>(classification.name) {
                RoundCompletionSummary(
                    outcomeId = "test:outcome",
                    classification = classification,
                    beneficiaryPlayerIds = emptySet(),
                    transitionDirective = RoundTransitionDirective.PassToNextSeat,
                    settledScoresByPlayerId = scores,
                    nextComboCountOverride = 1,
                )
            }
        }
    }

    /**
     * 建立強制結束的摘要。
     *
     * @param outcomeId 結果 ID。
     * @param beneficiaryPlayerIds 得利者。
     * @param responsiblePlayerIds 責任玩家。
     * @param nextComboCountOverride 指定的下一局連莊次數。
     * @return 摘要。
     */
    private fun forced(
        outcomeId: String = RoundConclusion.ForcedEnd.OUTCOME_ID,
        beneficiaryPlayerIds: Set<Uuid> = emptySet(),
        responsiblePlayerIds: Set<Uuid> = emptySet(),
        nextComboCountOverride: Int? = null,
    ): RoundCompletionSummary = RoundCompletionSummary(
        outcomeId = outcomeId,
        classification = RoundCompletionClassification.FORCED_END,
        beneficiaryPlayerIds = beneficiaryPlayerIds,
        responsiblePlayerIds = responsiblePlayerIds,
        transitionDirective = RoundTransitionDirective.PassToNextSeat,
        settledScoresByPlayerId = scores,
        nextComboCountOverride = nextComboCountOverride,
    )
}
