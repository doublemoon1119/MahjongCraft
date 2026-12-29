package com.doublemoon1119.mahjongcraft.logic.base

import com.doublemoon1119.mahjongcraft.logic.util.isKan
import com.doublemoon1119.mahjongcraft.logic.util.tile
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證標準牌集合，以及方位與副露種類對應的牌張判斷。 */
class StandardTilesTest {
    /** 34 種標準牌各出現一次，順序為數牌、風牌、白、發、中。 */
    @Test
    fun `all standard tiles are listed once in order`() {
        assertEquals(34, StandardTiles.ALL.toSet().size)
        assertEquals(34, StandardTiles.ALL.size)
        assertEquals(StandardTiles.SUITED + StandardTiles.WINDS + StandardTiles.DRAGONS, StandardTiles.ALL)
        assertEquals(listOf<Tile>(Tile.Honor.White, Tile.Honor.Green, Tile.Honor.Red), StandardTiles.DRAGONS)
    }

    /** 每個方位對應同名的風牌。 */
    @Test
    fun `winds map to their tiles`() {
        assertEquals(StandardTiles.WINDS, Wind.entries.map { it.tile })
    }

    /** 三種槓是槓，其他副露不是。 */
    @Test
    fun `only the three kan types are kans`() {
        val types = listOf(MeldType.Chi, MeldType.Pon, MeldType.OpenKan, MeldType.ClosedKan, MeldType.AddedKan)

        assertEquals(listOf(MeldType.OpenKan, MeldType.ClosedKan, MeldType.AddedKan), types.filter { it.isKan })
    }
}
