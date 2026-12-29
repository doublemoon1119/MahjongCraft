package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.opening

import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallRingLayoutSupport
import com.doublemoon1119.mahjongcraft.logic.table.opening.OpeningDiceRollRequest
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningCompletion
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningContext
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningProcedure
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningStep

/**
 * 國標麻將的兩次擲骰開門。
 *
 * 1. 莊家擲兩顆骰子，從自己開始逆時針數到總點數的玩家擲第二次。
 * 2. 兩次的點數相加，從第二次擲骰者面前牌牆的右端數相同墩數，從下一墩開始摸牌。超過一面的墩數時，接著數左邊那一面。
 *
 * @property stacksPerSide 每面牌牆的墩數。
 */
class GuobiaoRoundOpeningProcedure(private val stacksPerSide: Int) : RoundOpeningProcedure {
    init {
        require(stacksPerSide > 0) { "Stacks per side must be positive" }
    }

    override val supportedDiceCounts: Set<Int> = setOf(DICE_COUNT)

    override fun next(context: RoundOpeningContext): RoundOpeningStep {
        val dealerId = context.fixedDealerPlayerId ?: context.provisionalPlayerId
        val players = context.playerIdsInTurnOrder
        require(players.size == SIDE_COUNT) { "Guobiao opening requires four players" }
        val firstRoll = context.rolls.getOrNull(0)
            ?: return RoundOpeningStep.Roll(OpeningDiceRollRequest(playerId = dealerId, diceCount = DICE_COUNT))
        val throwerOffset = (firstRoll.dice.total - 1) % SIDE_COUNT
        val secondRoll = context.rolls.getOrNull(1)
            ?: return RoundOpeningStep.Roll(
                request = OpeningDiceRollRequest(
                    playerId = players[(players.indexOf(dealerId) + throwerOffset) % SIDE_COUNT],
                    diceCount = DICE_COUNT,
                ),
            )
        require(context.rolls.size == 2) { "Guobiao opening uses exactly two rolls" }
        val throwerSide = WallRingLayoutSupport.sideCountedFromDealer(firstRoll.dice.total)
        val stackIndex = firstRoll.dice.total + secondRoll.dice.total - 1
        return RoundOpeningStep.Complete(
            result = RoundOpeningCompletion(
                dealerPlayerId = dealerId,
                wallOpening = WallOpening(
                    wallSideOffsetFromDealer = (throwerSide + stackIndex / stacksPerSide) % SIDE_COUNT,
                    stacksFromRight = stackIndex % stacksPerSide + 1,
                ),
            ),
        )
    }

    private companion object {
        /** 每次擲骰的骰子數。 */
        const val DICE_COUNT: Int = 2

        /** 玩家數與牌牆面數。 */
        const val SIDE_COUNT: Int = 4
    }
}
