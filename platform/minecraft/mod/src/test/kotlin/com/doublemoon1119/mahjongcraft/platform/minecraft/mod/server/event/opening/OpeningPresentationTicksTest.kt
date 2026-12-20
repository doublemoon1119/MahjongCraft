package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpeningPresentationTicksTest {
    /** 牌牆不與開局擠在同一個 tick。 */
    @Test
    fun `the wall waits for the tick after the opening is published`() {
        assertEquals(101L, OpeningPresentationTicks.earliestWallTick(publishedTick = 100L))
    }

    /** 發牌不與牌牆擠在同一個 tick。 */
    @Test
    fun `the deal waits for the tick after the wall`() {
        assertEquals(101L, OpeningPresentationTicks.earliestDealTick(WallOutcome.Started(time = 100L)))
        assertEquals(101L, OpeningPresentationTicks.earliestDealTick(WallOutcome.NoWall(time = 100L)))
    }

    /** 牌牆失敗時發牌不等待。 */
    @Test
    fun `a failed wall does not delay the deal`() {
        assertNull(OpeningPresentationTicks.earliestDealTick(WallOutcome.Failed(time = 100L)))
    }
}
