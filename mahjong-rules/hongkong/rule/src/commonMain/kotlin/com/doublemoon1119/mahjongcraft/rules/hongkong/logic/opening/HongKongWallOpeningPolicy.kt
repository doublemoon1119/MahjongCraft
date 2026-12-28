package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.opening

import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallRingLayoutSupport
import com.doublemoon1119.mahjongcraft.logic.table.opening.WallOpeningPolicy

/**
 * 香港麻將的開門：莊家擲三顆骰子，從莊家逆時針數到總點數的牌牆，再從那一面的右端數相同墩數開門。
 *
 * 總點數超過一面的墩數時，接著數左邊那一面。例如不使用花牌時每面 17 墩，擲出 18 點會多數一墩。
 *
 * @property stacksPerSide 每面牌牆的墩數。
 */
class HongKongWallOpeningPolicy(private val stacksPerSide: Int) : WallOpeningPolicy {
    override val diceCount: Int = 3

    override fun resolve(diceRoll: DiceRollResult): WallOpening {
        require(diceRoll.values.size == diceCount) { "Hong Kong wall opening requires $diceCount dice" }
        val side = WallRingLayoutSupport.sideCountedFromDealer(diceRoll.total)
        val stackIndex = diceRoll.total - 1
        return WallOpening(
            wallSideOffsetFromDealer = (side + stackIndex / stacksPerSide) % WallRingLayoutSupport.FOUR_SIDE_COUNT,
            stacksFromRight = stackIndex % stacksPerSide + 1,
        )
    }
}
