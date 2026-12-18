package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionContext
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionDecision
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundTransition
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.player
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.table
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 四川麻將依實際開局數結束整場。 */
class SichuanMatchProgressionPolicyTest {
    /** 連莊的局也算一局：打滿 4 局就結束，未滿時連莊重打同一局位。 */
    @Test
    fun `every round counts including repeated dealers`() {
        val policy = SichuanMatchProgressionPolicy(totalRounds = 4)
        val state = table(player(Wind.SOUTH))

        assertEquals(MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound), policy.decide(context(state.copy(roundSerial = 2), RoundTransitionDirective.RepeatDealer)))
        assertIs<MatchProgressionDecision.EndMatch>(policy.decide(context(state.copy(roundSerial = 3), RoundTransitionDirective.RepeatDealer)))
        val advanced = assertIs<MatchProgressionDecision.ContinueMatch>(policy.decide(context(state, RoundTransitionDirective.PassToNextSeat)))
        assertIs<MatchRoundTransition.AdvanceTo>(advanced.transition)
    }

    /**
     * 建立結算後的情境。
     *
     * @param state 結算後的桌況。
     * @param directive 下一局莊家。
     * @return 情境。
     */
    private fun context(state: TableState, directive: RoundTransitionDirective): MatchProgressionContext = MatchProgressionContext(
        tableState = state,
        completion = RoundCompletionSummary(
            outcomeId = "mahjongcraft:test_outcome",
            classification = RoundCompletionClassification.WIN,
            beneficiaryPlayerIds = emptySet(),
            transitionDirective = directive,
            settledScoresByPlayerId = state.players.associate { it.id to it.score },
            nextComboCountOverride = null,
        ),
        rankedPlayerIds = state.players.map { it.id },
    )
}
