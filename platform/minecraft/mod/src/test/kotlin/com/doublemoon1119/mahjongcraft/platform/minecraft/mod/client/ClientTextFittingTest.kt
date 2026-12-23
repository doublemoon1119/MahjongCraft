package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client

import net.minecraft.network.chat.Component
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證 client 文字裁切的寬度邊界與省略號行為。 */
class ClientTextFittingTest {
    /** 非正寬度會回傳空文字。 */
    @Test
    fun `non positive width returns empty text`() {
        assertEquals("", fitClientText(Component.literal("text"), 0) { it.string.length }.string)
    }

    /** 剛好容納的文字不會被改寫。 */
    @Test
    fun `text that fits is preserved`() {
        assertEquals("text", fitClientText(Component.literal("text"), 4) { it.string.length }.string)
    }

    /** 過寬文字會保留可容納的前綴並附加省略號。 */
    @Test
    fun `wide text receives an ellipsis`() {
        assertEquals("t...", fitClientText(Component.literal("text too wide"), 4) { it.string.length }.string)
    }

    /** 連省略號都放不下時不顯示文字，不會超出可用寬度。 */
    @Test
    fun `width below the ellipsis returns empty text`() {
        assertEquals("", fitClientText(Component.literal("text"), 2) { it.string.length }.string)
    }
}
