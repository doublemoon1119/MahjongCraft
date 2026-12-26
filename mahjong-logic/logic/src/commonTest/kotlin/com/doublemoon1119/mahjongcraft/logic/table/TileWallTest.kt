package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 針對 [TileWall] 進行單元測試。
 *
 * [TileWall] 為不可變值物件，[TileWall.draw] 透過 [TileWall.DrawResult] 回傳摸到的牌與新的牌山狀態，
 * 因此測試以 `wall = result.wall` 的重新賦值方式驗證。
 */
class TileWallTest {

    /**
     * 驗證從牌山前方摸牌的邏輯，是否正確減少牌山數量。
     */
    @Test
    fun `test drawing from wall`() {
        val tiles = listOf(
            FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1)),
            FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 2)),
        )
        var wall = TileWall(tiles)

        assertEquals(2, wall.remainingCount)

        val firstDraw = wall.draw()
        assertNotNull(firstDraw.tile)
        wall = firstDraw.wall
        assertEquals(1, wall.remainingCount)

        val secondDraw = wall.draw()
        assertNotNull(secondDraw.tile)
        wall = secondDraw.wall
        assertEquals(0, wall.remainingCount)

        // 牌山空了應返回 null，且牌山狀態不變
        val thirdDraw = wall.draw()
        assertNull(thirdDraw.tile)
        assertEquals(0, thirdDraw.wall.remainingCount)
    }

    /** 驗證尾端取牌回傳最後一張，且不修改原本牌堆。 */
    @Test
    fun `test drawing from wall tail`() {
        val first = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val last = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 2))
        val wall = TileWall(listOf(first, last))

        val result = wall.drawLast()

        assertEquals(last, result.tile)
        assertEquals(listOf(first), result.wall.getAllTiles())
        assertEquals(listOf(first, last), wall.getAllTiles())
        val emptyResult = TileWall().drawLast()
        assertNull(emptyResult.tile)
        assertEquals(0, emptyResult.wall.remainingCount)
    }

    /**
     * 驗證獲取所有牌的列表後，摸牌不會影響原本已取得的列表或原本的牌山實例。
     */
    @Test
    fun `test getAllTiles returns immutable list copy`() {
        val wall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Honor.West)))

        val allTiles = wall.getAllTiles()
        assertEquals(1, allTiles.size)

        // 從新回傳的牌山實例摸牌，不應影響原本的 wall 或先前取得的 allTiles
        val afterDraw = wall.draw().wall
        assertEquals(1, allTiles.size)
        assertEquals(1, wall.remainingCount, "The original wall instance should remain unchanged.")
        assertEquals(0, afterDraw.remainingCount)
    }

    /** 補牌時每墩先取上層再取下層：完整的最後一墩取倒數第二張，剩一張時取最後一張。 */
    @Test
    fun `replacements take the upper tile of each stack first`() {
        val tiles = (1..5).map { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it)) }
        var wall = TileWall(tiles.take(4))
        val drawn = List(4) { replacementsDrawn ->
            wall.drawReplacement(replacementsDrawn).also { wall = it.wall }.tile
        }

        assertEquals(listOf(tiles[2], tiles[3], tiles[0], tiles[1]), drawn)
        assertNull(wall.drawReplacement(replacementsDrawn = 4).tile)
        assertEquals(tiles[4], TileWall(tiles.takeLast(1)).drawReplacement(replacementsDrawn = 0).tile)
        assertFailsWith<IllegalArgumentException> { wall.drawReplacement(replacementsDrawn = -1) }
    }
}
