package com.doublemoon1119.mahjongcraft.logic.base

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證 [FlowerTiles] 的花牌、順序與判斷。 */
class FlowerTilesTest {
    /** 識別碼會寫入存檔，不能改變。 */
    @Test
    fun `the ids and their order stay the same`() {
        assertEquals(
            expected = listOf("spring", "summer", "autumn", "winter", "plum", "orchid", "chrysanthemum", "bamboo").map { "mahjongcraft:flower/$it" },
            actual = FlowerTiles.ALL.map { it.toString() },
        )
        assertEquals(FlowerTiles.ALL, FlowerTiles.SEASONS + FlowerTiles.PLANTS)
    }

    /** 只有這八張算花牌，其他擴充牌與標準牌都不算。 */
    @Test
    fun `only the eight tiles are flowers`() {
        assertTrue(FlowerTiles.ALL.all { FlowerTiles.isFlower(Tile.Extension(it)) })
        assertFalse(FlowerTiles.isFlower(Tile.Extension(TileTypeId.parse("example:flower/lotus"))))
        assertTrue(StandardTiles.ALL.none(FlowerTiles::isFlower))
    }
}
