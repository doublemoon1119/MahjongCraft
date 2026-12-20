package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證各面墩數不同的牌牆一圈編號、循環與從牌牆位置算出墩數。 */
class TileWallSideStacksTest {
    private val uneven = TileWallSideStacks(listOf(14, 13, 14, 13))

    /** 一圈的編號依面的順序接續，短的一面之後緊接下一面的第一墩。 */
    @Test
    fun `circular index continues across sides of different lengths`() {
        assertEquals(0, uneven.circularIndex(side = 0, stack = 0))
        assertEquals(14, uneven.circularIndex(side = 1, stack = 0))
        assertEquals(27, uneven.circularIndex(side = 2, stack = 0))
        assertEquals(53, uneven.circularIndex(side = 3, stack = 12))
        assertEquals(54, uneven.total)
        assertEquals(14, uneven.longest)
    }

    /** 編號換回面與墩位時，超出一圈依面數循環。 */
    @Test
    fun `position at wraps around the whole wall`() {
        assertEquals(TileWallPosition(side = 1, stack = 12, layer = 1), uneven.positionAt(26, layer = 1))
        assertEquals(TileWallPosition(side = 0, stack = 0, layer = 0), uneven.positionAt(54))
        assertEquals(TileWallPosition(side = 3, stack = 12, layer = 0), uneven.positionAt(-1))
    }

    /** 每面最後一墩依該面自己的墩數判斷。 */
    @Test
    fun `last stack of a side follows that side's length`() {
        assertTrue(uneven.isLastStackOfSide(13))
        assertTrue(uneven.isLastStackOfSide(26))
        assertFalse(uneven.isLastStackOfSide(27))
        assertTrue(uneven.isLastStackOfSide(53))
    }

    /** 超出一面墩數的墩位不屬於這副牌牆。 */
    @Test
    fun `a stack past the end of a short side is rejected`() {
        assertFailsWith<IllegalArgumentException> { uneven.circularIndex(side = 1, stack = 13) }
    }

    /** 完整牌牆的位置算出每面各自的墩數。 */
    @Test
    fun `side stacks come from a full wall structure`() {
        val positions = uneven.counts.flatMapIndexed { side, count ->
            (0 until count).flatMap { stack -> (0..1).map { layer -> TileWallPosition(side, stack, layer) } }
        }

        assertEquals(uneven, TileWallSideStacks.of(positions))
    }
}
