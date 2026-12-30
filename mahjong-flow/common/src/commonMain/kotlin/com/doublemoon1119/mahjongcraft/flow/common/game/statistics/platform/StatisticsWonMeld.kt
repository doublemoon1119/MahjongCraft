package com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView

/**
 * 和牌時的一組副露。
 *
 * @property tiles 依擺出順序排列的牌面。
 * @property faceDownIndexes 以牌背呈現的牌在 [tiles] 中的位置。
 */
@MahjongCraftPlatformApi
data class StatisticsWonMeld(
    val tiles: List<TileFaceView>,
    val faceDownIndexes: Set<Int>,
) {
    init {
        require(faceDownIndexes.all { it in tiles.indices }) { "Face-down tiles must belong to the meld" }
    }
}
