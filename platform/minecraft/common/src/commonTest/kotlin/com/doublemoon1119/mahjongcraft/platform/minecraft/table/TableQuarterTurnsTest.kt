package com.doublemoon1119.mahjongcraft.platform.minecraft.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證桌面座標的直角旋轉。 */
class TableQuarterTurnsTest {
    @Test
    fun `the south side turns to each side of the table`() {
        val expected = mapOf(
            MahjongTableSide.SOUTH to (1.0 to 2.0),
            MahjongTableSide.WEST to (-2.0 to 1.0),
            MahjongTableSide.NORTH to (-1.0 to -2.0),
            MahjongTableSide.EAST to (2.0 to -1.0),
        )

        assertEquals(expected, MahjongTableSide.entries.associateWith { rotateQuarterTurns(1.0, 2.0, it.quarterTurns, ::Pair) })
    }

    @Test
    fun `a table facing north turns to each facing`() {
        val expected = mapOf(
            MahjongTableFacing.NORTH to (1.0 to 2.0),
            MahjongTableFacing.EAST to (-2.0 to 1.0),
            MahjongTableFacing.SOUTH to (-1.0 to -2.0),
            MahjongTableFacing.WEST to (2.0 to -1.0),
        )

        assertEquals(expected, MahjongTableFacing.entries.associateWith { rotateQuarterTurns(1.0, 2.0, it.quarterTurns, ::Pair) })
    }

    @Test
    fun `turning back by the same number of quarter turns restores the position`() {
        (0..3).forEach { turns ->
            val (x, z) = rotateQuarterTurns(1.0, 2.0, turns, ::Pair)

            assertEquals(1.0 to 2.0, rotateQuarterTurns(x, z, -turns, ::Pair))
        }
    }

    @Test
    fun `quarter turns match the yaw of sides and facings`() {
        assertEquals(MahjongTableSide.entries.associateWith { it.yaw }, MahjongTableSide.entries.associateWith { it.quarterTurns * 90.0f })
        assertEquals(listOf(0.0f, 90.0f, 180.0f, 270.0f), MahjongTableFacing.entries.map { it.quarterTurnYaw })
    }
}
