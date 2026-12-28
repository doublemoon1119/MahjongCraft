package com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer

import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallRingLayoutSupport
import com.doublemoon1119.mahjongcraft.logic.table.opening.WallOpeningPolicy

/**
 * 三人日本麻將的雙骰牌牆開門規則。
 *
 * 從莊家起逆時針在三面牌牆之間數骰子總點數決定牌牆面，再從該面玩家視角的右端數相同墩數建立缺口。
 * 雙骰總和 `2..12` 不會超過每面 18 墩。
 */
object ThreePlayerRiichiWallOpeningPolicy : WallOpeningPolicy {
    /** 使用兩顆六面骰。 */
    override val diceCount: Int = 2

    /**
     * 依雙骰總點數解析牌牆面與從右側計算的墩數。
     *
     * @param diceRoll 骰子結果。必須恰有 [diceCount] 顆。
     * @return 開門所在牌牆面，以及從該面右側計算的墩數。
     */
    override fun resolve(diceRoll: DiceRollResult): WallOpening {
        require(diceRoll.values.size == diceCount) {
            "Three-player riichi wall opening requires exactly $diceCount dice"
        }
        return WallOpening(
            wallSideOffsetFromDealer = WallRingLayoutSupport.sideCountedFromDealer(
                count = diceRoll.total,
                sideCount = ThreePlayerRiichiWallLayout.SIDE_COUNT,
            ),
            stacksFromRight = diceRoll.total,
        )
    }
}
