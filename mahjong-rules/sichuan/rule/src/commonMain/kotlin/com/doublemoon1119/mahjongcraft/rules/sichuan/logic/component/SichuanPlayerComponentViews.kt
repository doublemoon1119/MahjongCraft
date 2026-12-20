package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewType

/** 四川麻將玩家允許交付給讀取者的規則資料。 */
object SichuanPlayerComponentViews {
    /** 公開的定缺花色。定缺之前沒有此項。 */
    val VOID_SUIT: ComponentViewType<Tile.Suit> = ComponentViewType(
        id = "mahjongcraft:sichuan/player_view/void_suit",
        valueClass = Tile.Suit::class,
        copyValue = { it },
    )

    /** 只交付本人：放過和牌後、到下次摸牌前，放過的最高番數。沒有放過和牌時沒有此項。 */
    val PASSED_WIN_FAN: ComponentViewType<Int> = ComponentViewType(
        id = "mahjongcraft:sichuan/player_view/passed_win_fan",
        valueClass = Int::class,
        copyValue = { it },
    )
}
