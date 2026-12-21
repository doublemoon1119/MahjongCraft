package com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/**
 * 套用擴充動作時讀到的局面，交給 [ExtensionGameCommandContext.applyAction] 的 transform。只在該次呼叫中有效。
 *
 * 由 MahjongCraft 建立，之後可能增加屬性。
 */
interface ExtensionActionState {
    /** 目前的牌桌狀態。 */
    val tableState: TableState

    /** 動作需要從牌山摸牌、但牌山已摸完時回傳的錯誤，由 MahjongCraft 接著處理流局。 */
    val wallExhausted: GameError.WallExhausted
}
