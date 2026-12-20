package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionContext
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionDecision
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionPolicy
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPosition
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundTransition
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective

/**
 * 四川麻將打滿選定的局數就結束整場。連莊的局也算一局。
 *
 * @property totalRounds 一場打幾局。
 */
class SichuanMatchProgressionPolicy(private val totalRounds: Int) : MatchProgressionPolicy {
    init {
        require(totalRounds > 0) { "Sichuan match length must be positive" }
    }

    override fun decide(context: MatchProgressionContext): MatchProgressionDecision {
        val state = context.tableState
        if (state.roundSerial + 1 >= totalRounds) return MatchProgressionDecision.EndMatch(BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED)
        return when (context.completion.transitionDirective) {
            RoundTransitionDirective.RepeatDealer -> MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound)
            RoundTransitionDirective.PassToNextSeat, is RoundTransitionDirective.PassTo -> MatchProgressionDecision.ContinueMatch(
                transition = MatchRoundTransition.AdvanceTo(nextPosition(state.roundPosition, state.playerCount)),
            )
        }
    }

    /**
     * 換莊後的局位，只用來顯示第幾局，不影響局數。
     *
     * @param current 目前局位。
     * @param playerCount 玩家人數。
     * @return 下一個局位。
     */
    private fun nextPosition(current: MatchRoundPosition, playerCount: Int): MatchRoundPosition {
        val nextIndex = current.sequenceIndex + 1
        val winds = Wind.entries
        return MatchRoundPosition(
            sequenceIndex = nextIndex,
            prevalentWind = winds[(nextIndex / playerCount).coerceAtMost(winds.lastIndex)],
            localRoundNumber = nextIndex % playerCount + 1,
        )
    }
}
