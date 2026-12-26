package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 香港麻將八張花牌的穩定 ID。 */
object HongKongTileTypes {
    /** 春，東家的門風花。 */
    val SPRING: TileTypeId = TileTypeId.parse(MahjongCraftMetadata.id("hongkong/spring"))

    /** 夏，南家的門風花。 */
    val SUMMER: TileTypeId = TileTypeId.parse(MahjongCraftMetadata.id("hongkong/summer"))

    /** 秋，西家的門風花。 */
    val AUTUMN: TileTypeId = TileTypeId.parse(MahjongCraftMetadata.id("hongkong/autumn"))

    /** 冬，北家的門風花。 */
    val WINTER: TileTypeId = TileTypeId.parse(MahjongCraftMetadata.id("hongkong/winter"))

    /** 梅，東家的門風花。 */
    val PLUM: TileTypeId = TileTypeId.parse(MahjongCraftMetadata.id("hongkong/plum"))

    /** 蘭，南家的門風花。 */
    val ORCHID: TileTypeId = TileTypeId.parse(MahjongCraftMetadata.id("hongkong/orchid"))

    /** 菊，西家的門風花。 */
    val CHRYSANTHEMUM: TileTypeId = TileTypeId.parse(MahjongCraftMetadata.id("hongkong/chrysanthemum"))

    /** 竹，北家的門風花。 */
    val BAMBOO: TileTypeId = TileTypeId.parse(MahjongCraftMetadata.id("hongkong/bamboo"))

    /** 四季牌，依東、南、西、北家的門風花排列。 */
    val SEASONS: List<TileTypeId> = listOf(SPRING, SUMMER, AUTUMN, WINTER)

    /** 四君子牌，依東、南、西、北家的門風花排列。 */
    val PLANTS: List<TileTypeId> = listOf(PLUM, ORCHID, CHRYSANTHEMUM, BAMBOO)

    /** 全部花牌 ID，先四季再四君子。 */
    val ALL: List<TileTypeId> = SEASONS + PLANTS

    /**
     * 判斷 [tile] 是否為香港麻將的花牌。
     *
     * @param tile 要檢查的牌。
     * @return 是花牌時為 true。
     */
    fun isFlower(tile: Tile): Boolean = tile is Tile.Extension && tile.typeId in ALL

    /**
     * 判斷 [tile] 是否為指定門風的門風花。
     *
     * @param tile 要檢查的牌。
     * @param seatWind 玩家的門風。
     * @return 是該門風的門風花時為 true。
     */
    fun isSeatFlower(tile: Tile, seatWind: Wind): Boolean = tile is Tile.Extension &&
        (tile.typeId == SEASONS[seatWind.ordinal] || tile.typeId == PLANTS[seatWind.ordinal])
}
