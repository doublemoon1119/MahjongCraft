package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndResolution
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionContext
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionDecision
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.table
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 國標麻將打滿局數才結束，每局都前進局位，每圈結束後換位。 */
class GuobiaoSeatRotationTest {
    /** 四圈的東、南、西、北家依固定的換位方式輪流，每人每圈各坐莊一次。北家在第三圈開始時接連坐莊。 */
    @Test
    fun `seats rotate after every wind for a full match`() {
        val policy = GuobiaoMatchProgressionPolicy(totalRounds = 16)
        var state = table()
        val original = state.players.map { it.id }
        val dealers = mutableListOf<Int>()
        val seatsByWind = mutableListOf<List<Int>>()
        val prevalentWinds = mutableListOf<Wind>()

        repeat(16) { round ->
            dealers += original.indexOf(state.dealerPlayerId)
            if (round % 4 == 0) {
                seatsByWind += List(4) { original.indexOf(state.players[(state.dealerIndex + it) % 4].id) }
                prevalentWinds += state.prevalentWind
            }
            val directive = GuobiaoSeatRotation.nextDealer(state)
            when (val decision = policy.decide(context(state, directive))) {
                is MatchProgressionDecision.ContinueMatch -> state = nextRound(state, decision, directive)
                is MatchProgressionDecision.EndMatch -> {
                    assertEquals(15, round)
                    assertEquals(MatchProgressionDecision.EndMatch(BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED), decision)
                }
            }
        }

        assertEquals(listOf(listOf(0, 1, 2, 3), listOf(1, 0, 3, 2), listOf(2, 3, 1, 0), listOf(3, 2, 0, 1)), seatsByWind)
        assertEquals(seatsByWind.flatten(), dealers)
        assertEquals(Wind.entries.toList(), prevalentWinds)
    }

    /** 一局與一圈的比賽從不換位。 */
    @Test
    fun `short matches end before any seat change`() {
        val state = table()

        assertIs<MatchProgressionDecision.EndMatch>(GuobiaoMatchProgressionPolicy(totalRounds = 1).decide(context(state, GuobiaoSeatRotation.nextDealer(state))))
        val next = assertIs<MatchProgressionDecision.ContinueMatch>(GuobiaoMatchProgressionPolicy(totalRounds = 4).decide(context(state, GuobiaoSeatRotation.nextDealer(state))))
        assertEquals(null, next.seatOrder)
    }

    /** 強制結束本局時沒有參數可寫，下一局與一般結束時相同。 */
    @Test
    fun `a forced round end passes the deal as usual`() {
        val state = table()

        assertEquals(emptyList(), GuobiaoForcedRoundEndDeclaration.parameters)
        assertEquals(ForcedRoundEndResolution.Accepted(RoundTransitionDirective.PassToNextSeat, nextComboCount = null), GuobiaoForcedRoundEndDeclaration.resolve(state, emptyMap()))
    }

    /** 套用換局決定，得到下一局的桌況。 */
    private fun nextRound(state: TableState, decision: MatchProgressionDecision.ContinueMatch, directive: RoundTransitionDirective): TableState {
        val advanced = state.advanceRound(decision.transition, directive, decision.seatOrder)
        return state.copy(
            players = advanced.players,
            dealerPlayerId = advanced.dealerPlayerId,
            roundSerial = advanced.roundSerial,
            roundNumber = advanced.roundNumber,
            prevalentWind = advanced.prevalentWind,
            roundPosition = advanced.roundPosition,
        )
    }

    /** 建立結算後的情境。 */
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
