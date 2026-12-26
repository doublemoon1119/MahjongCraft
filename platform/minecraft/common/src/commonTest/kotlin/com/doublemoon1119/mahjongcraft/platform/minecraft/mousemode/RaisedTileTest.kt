package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證選中的牌升起與放下。 */
class RaisedTileTest {
    /** 被測試的對象，一百毫秒完全升起。 */
    private val raised = RaisedTile(duration = 100.milliseconds)

    /** 第一張牌。 */
    private val first = Uuid.fromLongs(0L, 1L)

    /** 第二張牌。 */
    private val second = Uuid.fromLongs(0L, 2L)

    /** 選中的牌慢慢升起，然後停住。 */
    @Test
    fun `the selected tile rises and stays`() {
        raised.select(first, now = 1.seconds)

        assertEquals(0.5f, raised.heights(1.05.seconds).getValue(first), TOLERANCE)
        assertEquals(1.0f, raised.heights(5.seconds).getValue(first))
        assertEquals(first, raised.tileId)
    }

    /** 改選時從當下的高度接著放下，另一張升起。 */
    @Test
    fun `choosing another tile lowers the first from where it is`() {
        raised.select(first, now = 1.seconds)
        raised.select(second, now = 1.05.seconds)

        val heights = raised.heights(1.075.seconds)
        assertEquals(0.25f, heights.getValue(first), TOLERANCE)
        assertEquals(0.25f, heights.getValue(second), TOLERANCE)
        assertEquals(setOf(second), raised.heights(2.seconds).keys)
    }

    /** 取消選取後回到原位。 */
    @Test
    fun `clearing the selection returns the tile`() {
        raised.select(first, now = 1.seconds)
        raised.select(null, now = 2.seconds)

        assertNull(raised.tileId)
        assertEquals(emptyMap(), raised.heights(2.1.seconds))
    }

    private companion object {
        /** 高度比較容許的誤差。 */
        const val TOLERANCE = 0.001f
    }
}
