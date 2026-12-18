package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners

/** 四川麻將玩家攜帶的規則資料。 */
object SichuanPlayerComponents {
    /** 這一局定缺的花色。還沒定缺或不定缺時沒有此項。 */
    val VOID_SUIT: ComponentType<Tile.Suit> = ComponentType(
        id = "mahjongcraft:sichuan/player/void_suit",
        valueClass = Tile.Suit::class,
        copyValue = { it },
        target = BuiltInComponentOwners.PLAYER,
    )

    /** 放過和牌後、到下次摸牌前，放過的最高番數。這段期間不能和番數相同或更低的牌。沒有此項表示沒有限制。 */
    val PASSED_WIN_FAN: ComponentType<Int> = ComponentType(
        id = "mahjongcraft:sichuan/player/passed_win_fan",
        valueClass = Int::class,
        copyValue = { it },
        target = BuiltInComponentOwners.PLAYER,
    )
}
