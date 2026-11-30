package com.doublemoon1119.mahjongcraft.logic.judgment

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證向聽計算結果的範圍。 */
class ShantenResultTest {
    /** 尚未聽牌的向聽數至少為 1；0 與負數會被拒絕。 */
    @Test
    fun `a hand that is not ready is at least one tile away`() {
        assertEquals(1, ShantenResult.NotTenpai(1).shanten)
        listOf(0, -1).forEach { shanten ->
            assertFailsWith<IllegalArgumentException>("$shanten") { ShantenResult.NotTenpai(shanten) }
        }
    }
}
