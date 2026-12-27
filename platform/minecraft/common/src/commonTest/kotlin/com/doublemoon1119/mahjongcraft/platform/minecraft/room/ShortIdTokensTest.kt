package com.doublemoon1119.mahjongcraft.platform.minecraft.room

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證指令文字取自 ID 最後一段，重複時改用完整 ID。 */
class ShortIdTokensTest {
    /** 沒有重複的 ID 用最後一段，最後一段相同的都用完整 ID，順序不變。 */
    @Test
    fun `short tokens fall back to full ids when they collide`() {
        val tokens = shortIdTokens(listOf("test:config/length", "test:config/bonus", "other:bonus", "test:red"))

        assertEquals(
            expected = listOf(
                "length" to "test:config/length",
                "test:config/bonus" to "test:config/bonus",
                "other:bonus" to "other:bonus",
                "red" to "test:red",
            ),
            actual = tokens.toList(),
        )
    }
}
