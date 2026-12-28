package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.player
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.table
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.tiles
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.layout.HongKongWallLayout
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.opening.HongKongWallOpeningPolicy
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.wall.HongKongReplacementWall
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.wall.HongKongWallFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 香港麻將的牌張、牌牆、三顆骰子開門與牌牆尾端的補牌。 */
class HongKongWallTest {
    /** 使用花牌時 144 張、每面 18 墩，不使用時 136 張、每面 17 墩。 */
    @Test
    fun `the flower setting decides the tile count and the wall length`() {
        val withFlowers = HongKongRuleConfig()
        val withoutFlowers = HongKongRuleConfig(useFlowerTiles = false)

        assertEquals(144, HongKongWallFactory(withFlowers).composition().tileCount)
        assertEquals(136, HongKongWallFactory(withoutFlowers).composition().tileCount)
        assertEquals(List(4) { 18 }, HongKongWallLayout(withFlowers).sideStackCounts())
        assertEquals(List(4) { 17 }, HongKongWallLayout(withoutFlowers).sideStackCounts())
        assertEquals(HongKongTileTypes.ALL.size, HongKongWallFactory(withFlowers).composition().entries().count { it.value.tile is Tile.Extension && it.count == 1 })
    }

    /** 從數完的下一墩開始摸，先摸上層。剛好數完一整面時從左邊那一面的第一墩開始。沒有保留區。 */
    @Test
    fun `drawing starts after the counted stacks`() {
        assertEquals(TileWallPosition(side = 2, stack = 7, layer = 1), firstDraw(WallOpening(wallSideOffsetFromDealer = 2, stacksFromRight = 7)))
        assertEquals(TileWallPosition(side = 3, stack = 0, layer = 1), firstDraw(WallOpening(wallSideOffsetFromDealer = 2, stacksFromRight = 18)))
    }

    /** 三顆骰子的總點數從莊家逆時針數到開門的牌牆，再從右端數相同墩數。面序號是順時針編號，下家面前是 3。 */
    @Test
    fun `three dice pick the wall and the stacks`() {
        val offsets = mapOf(3 to 2, 4 to 1, 5 to 0, 6 to 3, 17 to 0, 18 to 3)

        offsets.forEach { (total, offset) ->
            val first = (total - 2).coerceAtMost(6)
            val second = (total - first - 1).coerceAtMost(6)
            val roll = DiceRollResult.of(listOf(first, second, total - first - second))
            assertEquals(WallOpening(wallSideOffsetFromDealer = offset, stacksFromRight = total), HongKongWallOpeningPolicy(stacksPerSide = 18).resolve(roll), "Total $total")
        }
        assertFailsWith<IllegalArgumentException> { HongKongWallOpeningPolicy(stacksPerSide = 18).resolve(DiceRollResult.of(listOf(1, 2))) }
    }

    /** 不論有沒有花牌，每一種點數都能開門。不使用花牌時，18 點數到下家，再接著數下家左邊，也就是莊家面前的第一墩。 */
    @Test
    fun `every roll opens the wall of the configured size`() {
        listOf(true, false).forEach { useFlowerTiles ->
            val config = HongKongRuleConfig(useFlowerTiles = useFlowerTiles)
            val module = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, config)
            val tiles = HongKongWallFactory(config).composition().createWall(Random(SEED)).getAllTiles()
            (1..6).forEach { die ->
                val opening = module.createWallOpeningPolicy().resolve(DiceRollResult.of(List(3) { die }))
                assertEquals(tiles.size, module.createWallLayout(playerCount = 4).resolve(tiles, opening).drawOrder.size)
            }
        }
        val opening = HongKongWallOpeningPolicy(stacksPerSide = 17).resolve(DiceRollResult.of(listOf(6, 6, 6)))
        assertEquals(WallOpening(wallSideOffsetFromDealer = 0, stacksFromRight = 1), opening)
    }

    /** 補牌從最後一墩開始，每墩先取上層。花牌與槓都算一次補牌。 */
    @Test
    fun `replacements take the upper tile of the last stack first`() {
        val wall = tiles("1234m")
        val fresh = table(player(Wind.SOUTH, flowers = listOf(flower(HongKongTileTypes.SPRING))), wall = wall)
        val first = HongKongReplacementWall.draw(fresh)
        val second = HongKongReplacementWall.draw(
            tableState = table(
                player(Wind.SOUTH, flowers = listOf(flower(HongKongTileTypes.SPRING))),
                player(Wind.WEST, hand("1p", melds = listOf("ankan 2222p"))),
                wall = first.wall.getAllTiles(),
            ),
        )

        assertEquals(listOf(wall[2], wall[3]), listOf(first.tile, second.tile))
        assertEquals(wall.take(2), second.wall.getAllTiles())
    }

    /** 一次亮出多張花時，依序補上層、下層。只剩一張時直接取那張，沒有牌時補不到。 */
    @Test
    fun `several flowers and a short wall are replaced in order`() {
        val wall = tiles("1234m")
        val flowers = listOf(flower(HongKongTileTypes.SPRING), flower(HongKongTileTypes.PLUM))
        val state = table(player(Wind.EAST, flowers = flowers), wall = wall)
        val first = HongKongReplacementWall.draw(state, replacementsDue = 2)
        val second = HongKongReplacementWall.draw(state.copy(tileWall = first.wall), replacementsDue = 1)

        assertEquals(listOf(wall[2], wall[3]), listOf(first.tile, second.tile))
        val last = tile("9s")
        assertEquals(last, HongKongReplacementWall.draw(table(player(Wind.EAST, flowers = flowers), wall = listOf(last))).tile)
        assertNull(HongKongReplacementWall.draw(table(player(Wind.EAST, flowers = flowers), wall = emptyList())).tile)
    }

    /** 手牌依萬、筒、條、風、箭、花排列。 */
    @Test
    fun `tiles sort with flowers last`() {
        val sorted = tiles("19m5p3sENCFB") + flower(HongKongTileTypes.SPRING) + flower(HongKongTileTypes.PLUM)

        assertEquals(sorted.map { it.tile }, sorted.shuffled(Random(SEED)).map { it.tile }.sortedWith(HongKongTileOrder))
    }

    /** 取得開門後摸到的第一張牌在牌牆上的位置。 */
    private fun firstDraw(opening: WallOpening): TileWallPosition {
        val config = HongKongRuleConfig()
        val tiles = HongKongWallFactory(config).composition().createWall(Random(SEED)).getAllTiles()
        val result = HongKongWallLayout(config).resolve(tiles, opening)
        assertEquals(144, result.drawOrder.size)
        assertTrue(result.reservedWallTiles.isEmpty())
        return result.structure.getValue(result.drawOrder.first().id)
    }

    private companion object {
        const val SEED = 7
    }
}
