package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContext

/**
 * 香港麻將計番所需的手牌與已確認情境。
 *
 * @property hand 不含食糊那張牌的手牌與已宣告的副露。
 * @property winningTileValue 獨立傳入的食糊牌。
 * @property isTsumo 是否自摸。
 * @property roundWind 圈風。
 * @property seatWind 門風。
 * @property useFlowerTiles 這一局是否使用花牌。
 * @property flowers 已補出的花牌。
 * @property situation 對局流程確認的食糊情境。
 */
data class HongKongHandValueContext(
    override val hand: Hand,
    override val winningTileValue: TileValue,
    override val isTsumo: Boolean,
    override val roundWind: Wind,
    override val seatWind: Wind,
    val useFlowerTiles: Boolean = true,
    val flowers: List<Tile> = emptyList(),
    val situation: HongKongWinSituation = HongKongWinSituation(),
) : HandValueContext {
    /** 沒有鳴牌也沒有開槓。暗槓也算破壞門前清。 */
    override val isMenzen: Boolean get() = hand.melds.isEmpty()
}
