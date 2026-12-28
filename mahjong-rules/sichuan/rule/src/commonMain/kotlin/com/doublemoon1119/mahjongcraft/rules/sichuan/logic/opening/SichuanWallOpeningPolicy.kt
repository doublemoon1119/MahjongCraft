package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.opening

import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallRingLayoutSupport
import com.doublemoon1119.mahjongcraft.logic.table.opening.WallOpeningPolicy

/**
 * 四川麻將的雙骰開門規則：以莊家為一，逆時針數兩骰總點數決定牌牆面，再從該面右端數相同墩數開門。
 *
 * 總點數最多 12，不超過最短一面的 13 墩。
 */
object SichuanWallOpeningPolicy : WallOpeningPolicy {
    override val diceCount: Int = 2

    override fun resolve(diceRoll: DiceRollResult): WallOpening {
        require(diceRoll.values.size == diceCount) { "Sichuan wall opening requires exactly $diceCount dice" }
        return WallOpening(
            wallSideOffsetFromDealer = WallRingLayoutSupport.sideCountedFromDealer(diceRoll.total),
            stacksFromRight = diceRoll.total,
        )
    }
}
