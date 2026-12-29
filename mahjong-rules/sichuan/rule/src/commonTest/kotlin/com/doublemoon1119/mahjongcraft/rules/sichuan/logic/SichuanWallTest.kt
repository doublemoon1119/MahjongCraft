package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.layout.SichuanWallLayout
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.opening.SichuanWallOpeningPolicy
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.wall.SichuanWallFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證四川麻將的 108 張牌、14／13 墩的牌牆、雙骰開門與手牌排序。 */
class SichuanWallTest {
    /** 牌組只有萬筒條，每種四張，共 108 張。 */
    @Test
    fun `the tile set has four of every suited tile and nothing else`() {
        val composition = SichuanWallFactory.composition()

        assertEquals(108, composition.tileCount)
        assertEquals(27, composition.entries().size)
        assertTrue(composition.entries().all { it.value.tile is Tile.Numeric && it.count == 4 })
    }

    /** 莊家面前與對面 14 墩，左右兩面 13 墩，每張牌都可以摸，沒有保留區。 */
    @Test
    fun `the dealer's wall and the one opposite have fourteen stacks`() {
        val tiles = SichuanWallFactory.composition().createWall(Random(SEED)).getAllTiles()

        val result = SichuanWallLayout.resolve(tiles, WallOpening(wallSideOffsetFromDealer = 1, stacksFromRight = 12))

        assertEquals(listOf(14, 13, 14, 13), SichuanWallLayout.sideStackCounts())
        assertEquals(listOf(14, 13, 14, 13), (0..3).map { side -> result.structure.values.filter { it.side == side }.maxOf { it.stack + 1 } })
        assertEquals(108, result.drawOrder.size)
        assertTrue(result.reservedWallTiles.isEmpty())
        assertEquals(TileWallPosition(side = 1, stack = 12, layer = 1), result.structure.getValue(result.drawOrder.first().id))
    }

    /** 兩骰總點數從莊家逆時針數到開門的牌牆，2 點是下家、12 點是上家，再從該面右端數相同墩數，最多 12 墩，落在最短一面之內。 */
    @Test
    fun `two dice pick the side and the stack of the opening`() {
        assertEquals(WallOpening(wallSideOffsetFromDealer = 0, stacksFromRight = 5), SichuanWallOpeningPolicy.resolve(DiceRollResult.of(listOf(1, 4))))
        assertEquals(WallOpening(wallSideOffsetFromDealer = 1, stacksFromRight = 12), SichuanWallOpeningPolicy.resolve(DiceRollResult.of(listOf(6, 6))))
        assertEquals(WallOpening(wallSideOffsetFromDealer = 3, stacksFromRight = 2), SichuanWallOpeningPolicy.resolve(DiceRollResult.of(listOf(1, 1))))
    }

    /** 手牌依萬、筒、條排列，各花色由小到大。 */
    @Test
    fun `tiles sort by suit then value`() {
        val tiles = listOf(
            Tile.Numeric(Tile.Suit.Bamboo, 1),
            Tile.Numeric(Tile.Suit.Character, 9),
            Tile.Numeric(Tile.Suit.Dot, 3),
            Tile.Numeric(Tile.Suit.Character, 2),
        )

        assertEquals(
            expected = listOf(
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Bamboo, 1),
            ),
            actual = tiles.sortedWith(SichuanTileOrder),
        )
    }

    private companion object {
        const val SEED = 7
    }
}
