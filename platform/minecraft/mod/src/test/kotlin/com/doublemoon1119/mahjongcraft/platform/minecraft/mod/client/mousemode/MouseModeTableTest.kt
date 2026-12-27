package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證從桌上的牌找出麻將桌。 */
class MouseModeTableTest {
    /** 兩張桌子緊鄰時，牌算在自己的桌子上，即使它們偏向另一張桌子。 */
    @Test
    fun `tiles belong to the table below them when tables stand side by side`() {
        val own = MouseModeTable(BlockPos(0, 64, 0), MahjongTableFacing.NORTH)
        val neighbor = MouseModeTable(BlockPos(TABLE_WIDTH, 64, 0), MahjongTableFacing.EAST)

        assertEquals(own, MouseModeTable.nearest(listOf(neighbor, own), Vec3(1.7, 65.0, 0.5)))
        assertEquals(neighbor, MouseModeTable.nearest(listOf(neighbor, own), Vec3(2.3, 65.0, 0.5)))
    }

    /** 上下相疊的兩張桌子以高度分辨。 */
    @Test
    fun `tiles belong to the table at their height`() {
        val lower = MouseModeTable(BlockPos(0, 64, 0), MahjongTableFacing.NORTH)
        val upper = MouseModeTable(BlockPos(0, 67, 0), MahjongTableFacing.NORTH)

        assertEquals(lower, MouseModeTable.nearest(listOf(upper, lower), Vec3(0.5, 65.2, 0.5)))
    }

    /** 附近沒有桌子時找不到。 */
    @Test
    fun `nothing is found without a table`() {
        assertNull(MouseModeTable.nearest(emptyList(), Vec3.ZERO))
    }

    private companion object {
        /** 桌子的寬度，單位是格。 */
        const val TABLE_WIDTH = 3
    }
}
