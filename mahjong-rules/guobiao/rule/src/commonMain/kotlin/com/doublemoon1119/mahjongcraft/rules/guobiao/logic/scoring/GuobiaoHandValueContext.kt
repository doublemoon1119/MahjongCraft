package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContext

/**
 * 國標麻將計番所需的手牌與已確認情境。
 *
 * @property hand 不含和牌張的手牌與已宣告的副露。
 * @property winningTileValue 獨立傳入的和牌張。
 * @property isTsumo 是否自摸。
 * @property roundWind 圈風。
 * @property seatWind 門風。
 * @property flowers 已補出的花牌。
 * @property situation 對局流程確認的和牌情境。
 */
data class GuobiaoHandValueContext(
    override val hand: Hand,
    override val winningTileValue: TileValue,
    override val isTsumo: Boolean,
    override val roundWind: Wind,
    override val seatWind: Wind,
    val flowers: List<Tile> = emptyList(),
    val situation: GuobiaoWinSituation = GuobiaoWinSituation(),
) : HandValueContext {
    override val isMenzen: Boolean get() = hand.melds.all { it.type == MeldType.ClosedKan }
}
