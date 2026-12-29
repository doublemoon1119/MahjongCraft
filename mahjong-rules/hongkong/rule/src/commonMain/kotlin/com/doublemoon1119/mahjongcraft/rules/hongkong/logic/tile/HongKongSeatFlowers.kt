package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile

import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.logic.base.Wind

/** 香港麻將各門風的門風花，每個門風有四季與四君子各一張。 */
internal object HongKongSeatFlowers {
    /**
     * 判斷 [tile] 是否為指定門風的門風花。
     *
     * @param tile 要檢查的牌。
     * @param seatWind 玩家的門風。
     * @return 是該門風的門風花時為 true。
     */
    fun isSeatFlower(tile: Tile, seatWind: Wind): Boolean = tile is Tile.Extension && tile.typeId in flowersOf(seatWind)

    /**
     * 列出門風的門風花。
     *
     * @param seatWind 玩家的門風。
     * @return 該門風的兩張門風花。
     */
    private fun flowersOf(seatWind: Wind): List<TileTypeId> = when (seatWind) {
        Wind.EAST -> listOf(FlowerTiles.SPRING, FlowerTiles.PLUM)
        Wind.SOUTH -> listOf(FlowerTiles.SUMMER, FlowerTiles.ORCHID)
        Wind.WEST -> listOf(FlowerTiles.AUTUMN, FlowerTiles.CHRYSANTHEMUM)
        Wind.NORTH -> listOf(FlowerTiles.WINTER, FlowerTiles.BAMBOO)
    }
}
