package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證示意牌牆的開門、摸牌與王牌位置。 */
class GuideSceneWallTest {
    /** 沒有摸牌時整副牌牆都在，每個位置只有一張。 */
    @Test
    fun `a full wall uses every place once`() {
        val tiles = GuideSceneWall(drawnTiles = 0).tiles()

        assertEquals(136, tiles.size)
        assertEquals(136, tiles.distinctBy { Triple(it.side, it.stack, it.layer) }.size)
    }

    /** 從缺口往左摸，王牌留在缺口右邊，指示牌在第三墩上層，最靠近缺口的上層牌放到旁邊。 */
    @Test
    fun `the dead wall stays on the right of the opening`() {
        val tiles = GuideSceneWall(drawnTiles = 66, openingSide = 1, openingStack = 8, reservedStacks = 7, indicatorFace = "p5").tiles()
        val reserved = tiles.filter { it.isReserved }

        assertEquals(70, tiles.size)
        assertEquals(14, reserved.size)
        assertEquals(setOf(1), reserved.map { it.side }.toSet())
        assertEquals((1..8).toList(), reserved.map { it.stack }.distinct().sorted())
        assertEquals(listOf(0), reserved.filter { it.stack == 8 }.map { it.layer })
        assertEquals(listOf(0), reserved.filter { it.stack == 7 }.map { it.layer })
        assertEquals(listOf(5 to 1), tiles.filter { it.face != null }.map { it.stack to it.layer })
        assertEquals(70, tiles.distinctBy { Triple(it.side, it.stack, it.layer) }.size)
    }

    /** 摸走奇數張時，那一墩只剩下層。 */
    @Test
    fun `an odd number of draws leaves the lower tile of a stack`() {
        val first = GuideSceneWall(drawnTiles = 1).tiles().filter { it.side == 0 && it.stack == 0 }

        assertEquals(listOf(0), first.map { it.layer })
    }
}
