package com.doublemoon1119.mahjongcraft.logic.table.layout

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.opening.WallOpening
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 驗證環狀牌牆排列對保留墩數的範圍檢查。 */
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
            stacksPerSide = STACKS_PER_SIDE,
            reservedWallStacks = SIDE_COUNT * STACKS_PER_SIDE,
            sideCount = SIDE_COUNT,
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
                    stacksPerSide = STACKS_PER_SIDE,
                    reservedWallStacks = reserved,
                    sideCount = SIDE_COUNT,
                )
            }
        }
    }

    private companion object {
        const val SIDE_COUNT = 4
        const val STACKS_PER_SIDE = 2
    }
}
