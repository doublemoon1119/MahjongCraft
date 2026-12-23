package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 國標麻將八張花牌的穩定 ID。 */
object GuobiaoTileTypes {
    /** 春。 */
    val SPRING: TileTypeId = flower("spring")

    /** 夏。 */
    val SUMMER: TileTypeId = flower("summer")

    /** 秋。 */
    val AUTUMN: TileTypeId = flower("autumn")

    /** 冬。 */
    val WINTER: TileTypeId = flower("winter")

    /** 梅。 */
    val PLUM: TileTypeId = flower("plum")

    /** 蘭。 */
    val ORCHID: TileTypeId = flower("orchid")

    /** 竹。 */
    val BAMBOO: TileTypeId = flower("bamboo")

    /** 菊。 */
    val CHRYSANTHEMUM: TileTypeId = flower("chrysanthemum")

    /** 依春、夏、秋、冬、梅、蘭、菊、竹排列的全部花牌 ID。 */
    val ALL: List<TileTypeId> = listOf(SPRING, SUMMER, AUTUMN, WINTER, PLUM, ORCHID, CHRYSANTHEMUM, BAMBOO)

    /**
     * 判斷 [tile] 是否為國標麻將的花牌。
     *
     * @param tile 要檢查的牌。
     * @return 是花牌時為 true。
     */
    fun isFlower(tile: Tile): Boolean = tile is Tile.Extension && tile.typeId in ALL

    /**
     * 建立一張花牌的 ID。
     *
     * @param name 花牌的英文名稱。
     * @return 花牌 ID。
     */
    private fun flower(name: String): TileTypeId = TileTypeId.parse(MahjongCraftMetadata.id("guobiao/$name"))
}
