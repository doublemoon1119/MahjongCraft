package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證桌子中央的分排。 */
class CenterRowsTest {
    /** 每排最多三個，前面的排不比後面的少，順序不變。 */
    @Test
    fun `rows hold at most three and stay balanced`() {
        val sizes = (0..9).map { count -> CenterRows.of(count).map { it.count() } }

        assertEquals(
            expected = listOf(
                emptyList(),
                listOf(1),
                listOf(2),
                listOf(3),
                listOf(2, 2),
                listOf(3, 2),
                listOf(3, 3),
                listOf(3, 2, 2),
                listOf(3, 3, 2),
                listOf(3, 3, 3),
            ),
            actual = sizes,
        )
        assertEquals((0..7).toList(), CenterRows.of(8).flatten())
    }
}
