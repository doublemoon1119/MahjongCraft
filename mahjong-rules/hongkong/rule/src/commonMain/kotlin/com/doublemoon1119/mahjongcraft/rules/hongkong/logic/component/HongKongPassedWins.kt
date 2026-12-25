package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component

import com.doublemoon1119.mahjongcraft.logic.base.Tile

/**
 * 過水：放過食糊後，到自己下次摸牌前不能食的牌。其他聽的牌不受限制。
 *
 * @property tiles 放過的牌面。
 */
data class HongKongPassedWins(val tiles: Set<Tile>) {
    init {
        require(tiles.isNotEmpty()) { "Passed wins must name at least one tile" }
    }
}
