package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證各家與自己的分差。 */
class SignedScoreTest {
    /** 比自己多時為正，比自己少時為負，相同時為零。 */
    @Test
    fun `players ahead show a plus and players behind a minus`() {
        assertEquals("+3200", signedScoreText(scoreDifference(28_200, ownScore = 25_000)))
        assertEquals("−1000", signedScoreText(scoreDifference(24_000, ownScore = 25_000)))
        assertEquals("±0", signedScoreText(scoreDifference(25_000, ownScore = 25_000)))
    }

    /** 分數相差很大時不會溢位。 */
    @Test
    fun `extreme scores do not overflow`() {
        assertEquals("+4294967295", signedScoreText(scoreDifference(Int.MAX_VALUE, ownScore = Int.MIN_VALUE)))
    }
}
