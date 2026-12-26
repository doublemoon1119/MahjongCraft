package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component

import com.doublemoon1119.mahjongcraft.logic.component.ComponentViewType

/** 香港麻將玩家允許交付給讀取者的規則資料。 */
object HongKongPlayerComponentViews {
    /** 只交付本人、尚未解除的過水。 */
    val PASSED_WINS: ComponentViewType<HongKongPassedWins> = ComponentViewType(
        id = "mahjongcraft:hongkong/player_view/passed_wins",
        valueClass = HongKongPassedWins::class,
        copyValue = { it.copy() },
    )
}
