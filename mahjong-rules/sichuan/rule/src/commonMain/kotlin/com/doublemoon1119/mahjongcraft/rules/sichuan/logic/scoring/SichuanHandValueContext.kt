package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContext

/**
 * 四川麻將計番所需的牌況與情境。
 *
 * @property hand 不含和牌張的手牌及副露。
 * @property winningTileValue 獨立傳入的和牌張。
 * @property isTsumo 是否自摸。
 * @property roundWind 圈風，四川麻將計番不使用。
 * @property seatWind 門風，四川麻將計番不使用。
 * @property voidSuit 這位玩家定缺的花色。沒有定缺時為 null。
 * @property situation 和牌當下的情境。
 */
data class SichuanHandValueContext(
    override val hand: Hand,
    override val winningTileValue: TileValue,
    override val isTsumo: Boolean,
    override val roundWind: Wind,
    override val seatWind: Wind,
    val voidSuit: Tile.Suit?,
    val situation: SichuanWinSituation,
) : HandValueContext {
    override val isMenzen: Boolean get() = hand.melds.all { it.type == MeldType.ClosedKan }
}
