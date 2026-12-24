package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionContext
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionDecision
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionPolicy
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPosition
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundTransition

/**
 * 國標麻將打滿選定的局數就結束，每局都會前進局位。每圈結束時依 [GuobiaoSeatRotation] 換位，由新的東家坐莊，可能與上一局的莊家是同一人。
 *
 * @property totalRounds 一場打幾局。
 */
class GuobiaoMatchProgressionPolicy(private val totalRounds: Int) : MatchProgressionPolicy {
    init {
        require(totalRounds > 0) { "Guobiao match length must be positive" }
    }

    override fun decide(context: MatchProgressionContext): MatchProgressionDecision {
        val state = context.tableState
        val nextIndex = state.roundPosition.sequenceIndex + 1
        if (nextIndex >= totalRounds) return MatchProgressionDecision.EndMatch(BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED)
        val nextPosition = MatchRoundPosition(
            sequenceIndex = nextIndex,
            prevalentWind = Wind.entries[nextIndex / GuobiaoSeatRotation.ROUNDS_PER_WIND % Wind.entries.size],
            localRoundNumber = nextIndex % GuobiaoSeatRotation.ROUNDS_PER_WIND + 1,
        )
        return MatchProgressionDecision.ContinueMatch(
            transition = MatchRoundTransition.AdvanceTo(nextPosition),
            seatOrder = GuobiaoSeatRotation.nextSeatOrder(state),
        )
    }
}
