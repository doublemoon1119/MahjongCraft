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
}
