package com.doublemoon1119.mahjongcraft.logic.table.layout

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 驗證環狀牌牆排列對保留墩數的範圍檢查，以及各面墩數不同的牌牆。 */
class WallRingLayoutSupportTest {
    private val tiles = List(SIDE_COUNT * STACKS_PER_SIDE * 2) { index ->
        IdentifiedTile(Uuid.random(), Tile.Numeric(Tile.Suit.Character, (index % 9) + 1))
    }
    private val opening = WallOpening(wallSideOffsetFromDealer = 0, stacksFromRight = 1)

    /** 保留整圈牌牆時，每張牌都只出現一次。 */
    @Test
    fun `reserving every stack keeps each tile once`() {
        val result = WallRingLayoutSupport.resolve(
            shuffledTiles = tiles,
            opening = opening,
            sideStackCounts = List(SIDE_COUNT) { STACKS_PER_SIDE },
            reservedWallStacks = SIDE_COUNT * STACKS_PER_SIDE,
        )

        assertEquals(tiles.map { it.id }.toSet(), result.reservedWallTiles.map { it.id }.toSet())
        assertEquals(tiles.size, result.reservedWallTiles.size)
    }

    /** 保留墩數超過整圈或為負數時拒絕排列，不會重複使用同一墩。 */
    @Test
    fun `reserved stacks outside the ring are rejected`() {
        listOf(-1, SIDE_COUNT * STACKS_PER_SIDE + 1).forEach { reserved ->
            assertFailsWith<IllegalArgumentException> {
                WallRingLayoutSupport.resolve(
                    shuffledTiles = tiles,
                    opening = opening,
                    sideStackCounts = List(SIDE_COUNT) { STACKS_PER_SIDE },
                    reservedWallStacks = reserved,
                )
            }
        }
    }

    /** 各面墩數不同時，每面的位置依自己的墩數排列，開門缺口依該面墩數換算。 */
    @Test
    fun `sides of different lengths keep their own stack counts`() {
        val counts = listOf(3, 2, 3, 2)
        val unevenTiles = List(counts.sum() * 2) { index -> IdentifiedTile(Uuid.random(), Tile.Numeric(Tile.Suit.Dot, (index % 9) + 1)) }

        val result = WallRingLayoutSupport.resolve(
            shuffledTiles = unevenTiles,
            opening = WallOpening(wallSideOffsetFromDealer = 1, stacksFromRight = 2),
            sideStackCounts = counts,
            reservedWallStacks = 1,
        )

        val positions = result.structure.values
        assertEquals(counts, counts.indices.map { side -> positions.filter { it.side == side }.maxOf { it.stack + 1 } })
        // 第二面第二墩（全域第 4 墩）是保留區，摸牌從下一墩，也就是第三面第一墩開始。
        assertEquals(TileWallPosition(side = 1, stack = 1, layer = 1), result.structure.getValue(result.reservedWallTiles.first().id))
        assertEquals(TileWallPosition(side = 2, stack = 0, layer = 1), result.structure.getValue(result.drawOrder.first().id))
        assertEquals(unevenTiles.size, result.drawOrder.size + result.reservedWallTiles.size)
    }

    /** 開門缺口超出那一面的墩數時拒絕排列，即使其他面比較長。 */
    @Test
    fun `an opening past the end of a short side is rejected`() {
        val counts = listOf(3, 2, 3, 2)
        val unevenTiles = List(counts.sum() * 2) { IdentifiedTile(Uuid.random(), Tile.Numeric(Tile.Suit.Dot, 1)) }

        assertFailsWith<IllegalArgumentException> {
            WallRingLayoutSupport.resolve(
                shuffledTiles = unevenTiles,
                opening = WallOpening(wallSideOffsetFromDealer = 1, stacksFromRight = 3),
                sideStackCounts = counts,
                reservedWallStacks = 0,
            )
        }
    }

    /** 從莊家逆時針數玩家，換成順時針編號的面序號。數完一圈後繼續數。 */
    @Test
    fun `counting the players counter clockwise gives clockwise side indexes`() {
        assertEquals(listOf(0, 3, 2, 1, 0, 3), (1..6).map { WallRingLayoutSupport.sideCountedFromDealer(it) })
        assertEquals(listOf(0, 2, 1, 0), (1..4).map { WallRingLayoutSupport.sideCountedFromDealer(it, sideCount = 3) })
        assertFailsWith<IllegalArgumentException> { WallRingLayoutSupport.sideCountedFromDealer(0) }
    }

    private companion object {
        const val SIDE_COUNT = 4
        const val STACKS_PER_SIDE = 2
    }
}
