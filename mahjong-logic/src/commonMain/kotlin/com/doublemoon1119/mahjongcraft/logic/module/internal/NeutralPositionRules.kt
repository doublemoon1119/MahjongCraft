package com.doublemoon1119.mahjongcraft.logic.module.internal

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.module.DeclarationEffect
import com.doublemoon1119.mahjongcraft.logic.module.PositionRules
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.module.WinValue
/**
 * 不具任何規則知識的規則查詢：和牌價值一律回報無法判斷，宣告沒有效果，沒有不能榮和的牌、沒有依牌張加計的打點，
 * 也沒有宣告聽牌時打出的牌。
 */
object NeutralPositionRules : PositionRules {
    override fun winValue(
        view: PositionView,
        hand: Hand,
        winningTile: TileValue,
        isTsumo: Boolean,
        declarations: Set<GameAction.Extension>,
    ): WinValue = WinValue.Unknown

    override fun declarationEffect(view: PositionView, action: GameAction.Extension): DeclarationEffect = DeclarationEffect.NONE
}
