package com.doublemoon1119.mahjongcraft.logic.base

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/**
 * 春、夏、秋、冬、梅、蘭、菊、竹八張花牌的穩定 ID，由 MahjongCraft 登記，各規則可以直接使用。各清單都不能修改。
 *
 * - 只代表這八張牌。用不用花牌、門風對應與計分都由規則自己決定，不能從清單的順序推得。
 * - 清單的順序與牌面角落的數字是目前的預設，各地的排法可能不同。
 * - 其他花牌（例如琴、棋、書、畫）由使用它們的規則自己登記。
 */
object FlowerTiles {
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

    /** 菊。 */
    val CHRYSANTHEMUM: TileTypeId = flower("chrysanthemum")

    /** 竹。 */
    val BAMBOO: TileTypeId = flower("bamboo")

    /** 四季牌：春、夏、秋、冬。 */
    val SEASONS: List<TileTypeId> = buildList {
        add(SPRING)
        add(SUMMER)
        add(AUTUMN)
        add(WINTER)
    }

    /** 四君子牌：梅、蘭、菊、竹。 */
    val PLANTS: List<TileTypeId> = buildList {
        add(PLUM)
        add(ORCHID)
        add(CHRYSANTHEMUM)
        add(BAMBOO)
    }

    /** 依 [SEASONS]、[PLANTS] 排列的八張花牌。 */
    val ALL: List<TileTypeId> = buildList {
        addAll(SEASONS)
        addAll(PLANTS)
    }

    /**
     * 判斷 [tile] 是否為這八張花牌之一。
     *
     * @param tile 要檢查的牌。
     * @return 是這八張花牌之一時為 true。
     */
    fun isFlower(tile: Tile): Boolean = tile is Tile.Extension && tile.typeId in ALL

    /**
     * 建立一張花牌的 ID。
     *
     * @param name 花牌的英文名稱。
     * @return 花牌 ID。
     */
    private fun flower(name: String): TileTypeId = TileTypeId.parse(MahjongCraftMetadata.id("flower/$name"))
}
