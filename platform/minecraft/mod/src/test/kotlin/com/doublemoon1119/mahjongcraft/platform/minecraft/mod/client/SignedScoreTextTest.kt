package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證帶正負號的分數文字。 */
class SignedScoreTextTest {
    /** 正數帶加號，負數帶減號，零顯示正負零。 */
    @Test
    fun `a score change shows its sign`() {
        assertEquals("+8000", signedScoreText(8000))
        assertEquals("−3900", signedScoreText(-3900))
        assertEquals("±0", signedScoreText(0))
        assertEquals("−4294967295", signedScoreText(-4_294_967_295))
        assertEquals("−9223372036854775808", signedScoreText(Long.MIN_VALUE))
    }
}
