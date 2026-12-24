package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.base.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningContext
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningStep
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.player
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.table
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tiles
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.layout.GuobiaoWallLayout
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.opening.GuobiaoRoundOpeningProcedure
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.wall.GuobiaoReplacementWall
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.wall.GuobiaoWallFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 國標麻將的牌張、牌牆、兩次擲骰開門與牌牆尾端的補牌。 */
class GuobiaoWallTest {
    /** 使用花牌時 144 張、每面 18 墩，不使用時 136 張、每面 17 墩。 */
    @Test
    fun `the flower setting decides the tile count and the wall length`() {
        val withFlowers = GuobiaoRuleConfig()
        val withoutFlowers = GuobiaoRuleConfig(useFlowerTiles = false)

        assertEquals(144, GuobiaoWallFactory(withFlowers).composition().tileCount)
        assertEquals(136, GuobiaoWallFactory(withoutFlowers).composition().tileCount)
        assertEquals(List(4) { 18 }, GuobiaoWallLayout(withFlowers).sideStackCounts())
        assertEquals(List(4) { 17 }, GuobiaoWallLayout(withoutFlowers).sideStackCounts())
        assertEquals(GuobiaoTileTypes.ALL.size, GuobiaoWallFactory(withFlowers).composition().entries().count { it.value.tile is Tile.Extension && it.count == 1 })
    }

    /** 從數完的下一墩開始摸，先摸上層。剛好數完一整面時從左邊那一面的第一墩開始。沒有保留區。 */
    @Test
    fun `drawing starts after the counted stacks`() {
        assertEquals(TileWallPosition(side = 2, stack = 7, layer = 1), firstDraw(WallOpening(wallSideOffsetFromDealer = 2, stacksFromRight = 7)))
        assertEquals(TileWallPosition(side = 3, stack = 0, layer = 1), firstDraw(WallOpening(wallSideOffsetFromDealer = 2, stacksFromRight = 18)))
    }

    /** 莊家先擲，總點數從莊家逆時針數到第二位擲骰者。 */
    @Test
    fun `the first total picks the second thrower counterclockwise from the dealer`() {
        val players = List(4) { Uuid.random() }
        val procedure = GuobiaoRoundOpeningProcedure(stacksPerSide = 18)
        val expectedOffsets = mapOf(2 to 1, 3 to 2, 4 to 3, 5 to 0, 6 to 1, 7 to 2, 8 to 3, 9 to 0, 10 to 1, 11 to 2, 12 to 3)

        assertEquals(players[1], assertIs<RoundOpeningStep.Roll>(procedure.next(context(players, dealer = 1))).request.playerId)
        expectedOffsets.forEach { (total, offset) ->
            val step = assertIs<RoundOpeningStep.Roll>(procedure.next(context(players, dealer = 1, total)))
            assertEquals(players[(1 + offset) % 4], step.request.playerId, "First total $total")
        }
    }

    /** 從第二位擲骰者面前的牌牆右端數兩次的總和，超過一面時接著數左邊那一面。下家的牌牆在莊家右側。 */
    @Test
    fun `both totals count stacks from the second thrower's wall`() {
        assertEquals(WallOpening(wallSideOffsetFromDealer = 0, stacksFromRight = 7), opening(stacksPerSide = 18, 5, 2))
        assertEquals(WallOpening(wallSideOffsetFromDealer = 3, stacksFromRight = 4), opening(stacksPerSide = 18, 2, 2))
        assertEquals(WallOpening(wallSideOffsetFromDealer = 2, stacksFromRight = 18), opening(stacksPerSide = 18, 7, 11))
        assertEquals(WallOpening(wallSideOffsetFromDealer = 3, stacksFromRight = 1), opening(stacksPerSide = 17, 7, 11))
        assertEquals(WallOpening(wallSideOffsetFromDealer = 2, stacksFromRight = 6), opening(stacksPerSide = 18, 12, 12))
    }

    /** 補牌從最後一墩開始，每墩先取上層。花牌與槓都算一次補牌。 */
    @Test
    fun `replacements take the upper tile of the last stack first`() {
        val wall = tiles("1234m")
        val fresh = table(player(Wind.SOUTH, flowers = listOf(flower(GuobiaoTileTypes.SPRING))), wall = wall)
        val first = GuobiaoReplacementWall.draw(fresh)
        val second = GuobiaoReplacementWall.draw(
            tableState = table(
                player(Wind.SOUTH, flowers = listOf(flower(GuobiaoTileTypes.SPRING))),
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
        val flowers = listOf(flower(GuobiaoTileTypes.SPRING), flower(GuobiaoTileTypes.PLUM))
        val state = table(player(Wind.EAST, flowers = flowers), wall = wall)
        val first = GuobiaoReplacementWall.draw(state, replacementsDue = 2)
        val second = GuobiaoReplacementWall.draw(state.copy(tileWall = first.wall), replacementsDue = 1)

        assertEquals(listOf(wall[2], wall[3]), listOf(first.tile, second.tile))
        val last = tile("9s")
        assertEquals(last, GuobiaoReplacementWall.draw(table(player(Wind.EAST, flowers = flowers), wall = listOf(last))).tile)
        assertNull(GuobiaoReplacementWall.draw(table(player(Wind.EAST, flowers = flowers), wall = emptyList())).tile)
    }

    /** 手牌依萬、筒、條、風、箭、花排列。 */
    @Test
    fun `tiles sort with flowers last`() {
        val sorted = tiles("19m5p3sENCFB") + flower(GuobiaoTileTypes.SPRING) + flower(GuobiaoTileTypes.PLUM)

        assertEquals(sorted.map { it.tile }, sorted.shuffled(Random(SEED)).map { it.tile }.sortedWith(GuobiaoTileOrder))
    }

    /** 取得開門後摸到的第一張牌在牌牆上的位置。 */
    private fun firstDraw(opening: WallOpening): TileWallPosition {
        val config = GuobiaoRuleConfig()
        val tiles = GuobiaoWallFactory(config).composition().createWall(Random(SEED)).getAllTiles()
        val result = GuobiaoWallLayout(config).resolve(tiles, opening)
        assertEquals(144, result.drawOrder.size)
        assertTrue(result.reservedWallTiles.isEmpty())
        return result.structure.getValue(result.drawOrder.first().id)
    }

    /** 以兩次的總點數完成開門。 */
    private fun opening(stacksPerSide: Int, first: Int, second: Int): WallOpening = assertIs<RoundOpeningStep.Complete>(
        value = GuobiaoRoundOpeningProcedure(stacksPerSide).next(context(List(4) { Uuid.random() }, dealer = 0, first, second)),
    ).result.wallOpening.let(::assertNotNull)

    /** 建立已經擲出指定總點數的開局情境。 */
    private fun context(players: List<Uuid>, dealer: Int, vararg totals: Int): RoundOpeningContext = RoundOpeningContext(
        playerIdsInTurnOrder = players,
        firstRound = true,
        provisionalPlayerId = players[dealer],
        fixedDealerPlayerId = null,
        rolls = totals.mapIndexed { index, total ->
            val first = (total - 1).coerceAtMost(6)
            OpeningDiceRoll(index, players[dealer], DiceRollResult.of(listOf(first, total - first)))
        },
    )

    private companion object {
        const val SEED = 7
    }
}
