package com.doublemoon1119.mahjongcraft.rules.taiwan.logic.opening

import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallRingLayoutSupport
import com.doublemoon1119.mahjongcraft.logic.table.opening.WallOpeningPolicy

/**
 * 四人台灣麻將的三骰牌牆開門規則。
 *
 * 1. 以莊家為一，逆時針數三骰總點數（`3..18`）決定牌牆面。
 * 2. 從該面玩家視角的右端數相同墩數建立缺口。
 * 3. 缺口右側保留的墩數與再往右跨面延伸的墩數結合成固定張數的王牌。
 *
 * 形狀與四人日麻的雙骰公式（`RiichiWallOpeningPolicy`）相同，只是骰子數量、點數範圍不同。來源：
 * [華人麻將競技聯盟賽事規則](https://cml88.com/%E8%B3%BD%E4%BA%8B%E8%A6%8F%E5%89%87/)。
 */
object TaiwanWallOpeningPolicy : WallOpeningPolicy {
    /** 四人台灣麻將使用三顆六面骰。 */
    override val diceCount: Int = 3

    /** 依三骰總點數解析牌牆面與從右側計算的墩數。 */
    override fun resolve(diceRoll: DiceRollResult): WallOpening {
        require(diceRoll.values.size == diceCount) {
            "Taiwan wall opening requires exactly $diceCount dice"
        }
        return WallOpening(
            wallSideOffsetFromDealer = WallRingLayoutSupport.sideCountedFromDealer(diceRoll.total),
            stacksFromRight = diceRoll.total,
        )
    }
}
