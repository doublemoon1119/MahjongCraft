package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證本人拖曳手牌時的順序、讓位與恢復。 */
class HandRearrangementTest {
    /** 沒有拖曳過時沿用伺服器的順序。 */
    @Test
    fun `the server order is used until a tile is dragged`() {
        val hand = HandRearrangement()

        assertEquals(TILES, hand.arrange(TILES))
        assertFalse(hand.isArranged)
    }

    /** 拖到別的位置後，越過的牌各讓一格，而且從原本的位置移過去。 */
    @Test
    fun `crossed tiles make room for the dragged tile`() {
        val hand = HandRearrangement().apply { arrange(TILES) }

        assertTrue(hand.grab(TILES[0], column = 0.2))
        hand.dragTo(2.3)

        assertEquals(listOf(TILES[1], TILES[2], TILES[0], TILES[3]), hand.arrange(TILES))
        assertEquals(1.0, hand.shiftOf(TILES[1]))
        assertEquals(1.0, hand.shiftOf(TILES[2]))
        assertEquals(0.0, hand.shiftOf(TILES[3]))
        assertEquals(0.1, hand.shiftOf(TILES[0]), 1e-9)
        assertTrue(hand.release())
        hand.advance(2.seconds)
        assertTrue(hand.movingIds.isEmpty())
        assertEquals(listOf(TILES[1], TILES[2], TILES[0], TILES[3]), hand.arrange(TILES))
    }

    /** 拖出去又拖回原位不算改變。 */
    @Test
    fun `returning to the same place changes nothing`() {
        val hand = HandRearrangement().apply { arrange(TILES) }

        hand.grab(TILES[1], column = 1.0)
        hand.dragTo(3.0)
        hand.dragTo(1.1)

        assertFalse(hand.release())
        assertFalse(hand.isArranged)
    }

    /** 取消時恢復拖曳前的順序，包含之前自己排過的。 */
    @Test
    fun `cancelling restores the order from before the drag`() {
        val hand = HandRearrangement().apply { arrange(TILES) }
        hand.move(TILES[0], from = 0, to = 1)
        val before = hand.arrange(TILES)

        hand.grab(TILES[3], column = 3.0)
        hand.dragTo(0.0)
        hand.cancel()

        assertEquals(before, hand.arrange(TILES))
        assertFalse(hand.isDragging)
    }

    /** 打出的牌先留下空格，讓位後消失；新加入的牌接在最右邊。 */
    @Test
    fun `discards leave a gap in place and new tiles join on the right`() {
        val hand = HandRearrangement().apply { arrange(TILES) }
        hand.move(TILES[3], from = 3, to = 0)

        assertEquals(listOf(TILES[3], null, TILES[1], TILES[2]), hand.arrange(listOf(null, TILES[1], TILES[2], TILES[3])))
        assertEquals(listOf(TILES[3], TILES[1], TILES[2], DRAWN), hand.arrange(listOf(DRAWN, TILES[1], TILES[2], TILES[3])))
    }

    /** 拖曳中的牌離開手牌時結束拖曳，其餘的牌維持排好的順序。 */
    @Test
    fun `the drag ends when the dragged tile leaves the hand`() {
        val hand = HandRearrangement().apply { arrange(TILES) }
        hand.grab(TILES[0], column = 0.0)
        hand.dragTo(3.0)

        assertEquals(listOf(TILES[1], TILES[2], TILES[3]), hand.arrange(TILES.drop(1)))
        assertFalse(hand.isDragging)
        assertFalse(hand.release())
    }

    /** 拖曳中摸到的牌併進手牌時，拖曳繼續，順序沒有改變時不算改變。 */
    @Test
    fun `tiles joining during a drag do not count as a change`() {
        val hand = HandRearrangement().apply { arrange(TILES) }
        hand.grab(TILES[0], column = 0.0)
        hand.arrange(TILES + DRAWN)

        assertTrue(hand.isDragging)
        assertFalse(hand.release())
    }

    /** 新的一局整手都是新的牌，不再使用上一局的順序。 */
    @Test
    fun `a new hand starts from the server order`() {
        val hand = HandRearrangement().apply { arrange(TILES) }
        hand.move(TILES[0], from = 0, to = 2)
        val next = List(4) { Uuid.fromLongs(1L, it.toLong()) }

        assertEquals(next, hand.arrange(next))
        assertFalse(hand.isArranged)
    }

    /** 空格還在時不能開始拖曳，不在手牌中的牌也不能。 */
    @Test
    fun `tiles cannot be grabbed while the hand has a gap`() {
        val hand = HandRearrangement().apply { arrange(listOf(TILES[0], null, TILES[2])) }

        assertFalse(hand.grab(TILES[0], column = 0.0))
        hand.arrange(TILES)
        assertFalse(hand.grab(DRAWN, column = 4.0))
    }

    /** 把牌從一格拖到另一格並放開。 */
    private fun HandRearrangement.move(tileId: Uuid, from: Int, to: Int) {
        grab(tileId, column = from.toDouble())
        dragTo(to.toDouble())
        release()
    }

    private companion object {
        /** 立牌。 */
        val TILES: List<Uuid> = List(4) { Uuid.fromLongs(0L, it.toLong()) }

        /** 後來摸到的牌。 */
        val DRAWN: Uuid = Uuid.fromLongs(0L, 9L)
    }
}
