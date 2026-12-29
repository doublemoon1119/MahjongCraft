package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證 client 文字裁切的寬度邊界與省略號行為，以字數代替像素寬度。 */
class ClientTextFittingTest {
    /** 放得下的文字不變，剛好等於可用寬度也算放得下。 */
    @Test
    fun `text that fits is preserved`() {
        assertEquals("text", fitClientText("text", 4, String::length))
        assertEquals("", fitClientText("", 0, String::length))
    }

    /** 過寬的文字保留放得下的開頭並附加省略號，總寬度不超出可用寬度。 */
    @Test
    fun `wide text receives an ellipsis`() {
        assertEquals("tex…", fitClientText("text too wide", 4, String::length))
        assertEquals("…", fitClientText("text", 1, String::length))
    }

    /** 連省略號都放不下時不顯示文字。 */
    @Test
    fun `width below the ellipsis returns empty text`() {
        assertEquals("", fitClientText("text", 0, String::length))
        assertEquals("", fitClientText("text", -5, String::length))
    }

    /** 由兩個字元組成的符號不會只留下一半。 */
    @Test
    fun `a surrogate pair is not split`() {
        assertEquals("a…", fitClientText("a🀄b", 3, String::length))
    }
}
