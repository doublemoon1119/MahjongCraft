package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.FixedLengthMatchProgressionPolicy
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionContext
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionDecision
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionPolicy
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundTransition
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective

/**
 * 香港麻將打完選定局數後結束整場。莊家續莊時重打同一局，最後一局也一樣。
 *
 * @property totalRounds 選定的局數。
 */
class HongKongMatchProgressionPolicy(private val totalRounds: Int) : MatchProgressionPolicy {
    private val fixedLength = FixedLengthMatchProgressionPolicy(totalRounds)

    override fun decide(context: MatchProgressionContext): MatchProgressionDecision {
        val isLastRound = context.tableState.roundPosition.roundNumber >= totalRounds
        return when {
            !isLastRound -> fixedLength.decide(context)
            context.completion.transitionDirective == RoundTransitionDirective.RepeatDealer -> MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound)
            else -> MatchProgressionDecision.EndMatch(BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED)
        }
    }
}
