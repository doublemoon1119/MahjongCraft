package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailability
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證聽的牌依和牌資格分組。 */
class MouseModeWaitRowsTest {
    /** 沒有限制的牌排在最前面，同一種限制的牌排在一起。 */
    @Test
    fun `waits without a limit come first`() {
        val limited = waiting(1, "example:no_yaku")
        val free = waiting(4, WaitingTileAvailabilityIds.WIN_AVAILABLE)
        val alsoLimited = waiting(7, "example:no_yaku")

        val groups = MouseModeWaitRows.groupWaits(listOf(limited, free, alsoLimited))

        assertEquals(
            expected = listOf(
                WaitingTileAvailabilityIds.WIN_AVAILABLE to listOf(free),
                "example:no_yaku" to listOf(limited, alsoLimited),
            ),
            actual = groups,
        )
    }

    /**
     * 一張聽的牌。
     *
     * @param number 索子的數字。
     * @param availability 和牌資格。
     * @return 等待牌。
     */
    private fun waiting(number: Int, availability: String): WaitingTileAvailability = WaitingTileAvailability(
        tile = Tile.Numeric(Tile.Suit.Bamboo, number),
        remainingCount = 2,
        winAvailability = availability,
    )
}
