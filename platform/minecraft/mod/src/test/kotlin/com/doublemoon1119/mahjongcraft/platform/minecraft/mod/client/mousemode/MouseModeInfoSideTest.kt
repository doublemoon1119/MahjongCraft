package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證各家在畫面上的方向。 */
class MouseModeInfoSideTest {
    /** 坐在南側往北看時，東側在右手邊。換一個座位時，方向跟著自己轉。 */
    @Test
    fun `players appear on the side they sit on`() {
        fun sides(own: MahjongTableSide) = listOf(MahjongTableSide.SOUTH, MahjongTableSide.EAST, MahjongTableSide.NORTH, MahjongTableSide.WEST).map { MouseModeInfoSide.of(it, own) }

        assertEquals(listOf(MouseModeInfoSide.SELF, MouseModeInfoSide.RIGHT, MouseModeInfoSide.ACROSS, MouseModeInfoSide.LEFT), sides(own = MahjongTableSide.SOUTH))
        assertEquals(listOf(MouseModeInfoSide.RIGHT, MouseModeInfoSide.ACROSS, MouseModeInfoSide.LEFT, MouseModeInfoSide.SELF), sides(own = MahjongTableSide.WEST))
    }
}
