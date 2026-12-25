package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component

import com.doublemoon1119.mahjongcraft.logic.base.Tile

/**
 * 自上次摸牌後打過的牌，以及可以上、碰、槓卻放過的牌。會造成包牌時，不能再上、碰、槓同一種牌。
 *
 * @property tiles 打過與放過的牌面。
 */
data class HongKongPassedClaims(val tiles: Set<Tile>) {
    init {
        require(tiles.isNotEmpty()) { "Passed claims must name at least one tile" }
    }
}
