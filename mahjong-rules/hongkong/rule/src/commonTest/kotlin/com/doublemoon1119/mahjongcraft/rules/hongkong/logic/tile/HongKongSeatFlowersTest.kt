package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile

import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證 [HongKongSeatFlowers] 的門風對應。 */
class HongKongSeatFlowersTest {
    /** 東家是春與梅、南家是夏與蘭、西家是秋與菊、北家是冬與竹，其他花牌都不算。 */
    @Test
    fun `each wind has one season and one plant`() {
        val expected = mapOf(
            Wind.EAST to setOf(FlowerTiles.SPRING, FlowerTiles.PLUM),
            Wind.SOUTH to setOf(FlowerTiles.SUMMER, FlowerTiles.ORCHID),
            Wind.WEST to setOf(FlowerTiles.AUTUMN, FlowerTiles.CHRYSANTHEMUM),
            Wind.NORTH to setOf(FlowerTiles.WINTER, FlowerTiles.BAMBOO),
        )

        val actual = Wind.entries.associateWith { wind -> FlowerTiles.ALL.filter { HongKongSeatFlowers.isSeatFlower(Tile.Extension(it), wind) }.toSet() }

        assertEquals(expected, actual)
        assertTrue(Wind.entries.none { HongKongSeatFlowers.isSeatFlower(Tile.Honor.East, it) })
    }
}
