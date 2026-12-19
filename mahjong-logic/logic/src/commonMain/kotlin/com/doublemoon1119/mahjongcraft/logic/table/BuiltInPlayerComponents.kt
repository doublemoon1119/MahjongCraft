package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.component.ComponentType

/** 所有規則共用的玩家組件。 */
object BuiltInPlayerComponents {
    /** 本局已胡、本局仍在繼續時，手牌的擺法與公開範圍。沒有此項表示照一般手牌處理。 */
    val WINNER_HAND: ComponentType<WinnerHand> = ComponentType(
        id = "mahjongcraft:player/winner_hand",
        valueClass = WinnerHand::class,
        copyValue = { it },
        target = BuiltInComponentOwners.PLAYER,
    )
}
