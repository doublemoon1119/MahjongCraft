package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證各家與自己的分差。 */
class ScoreDifferenceTest {
    /** 比自己多時為正，比自己少時為負，相同時為零。 */
    @Test
    fun `players ahead are positive and players behind negative`() {
        assertEquals(3200, scoreDifference(28_200, ownScore = 25_000))
        assertEquals(-1000, scoreDifference(24_000, ownScore = 25_000))
        assertEquals(0, scoreDifference(25_000, ownScore = 25_000))
    }

    /** 分數相差很大時不會溢位。 */
    @Test
    fun `extreme scores do not overflow`() {
        assertEquals(4_294_967_295, scoreDifference(Int.MAX_VALUE, ownScore = Int.MIN_VALUE))
    }
}
