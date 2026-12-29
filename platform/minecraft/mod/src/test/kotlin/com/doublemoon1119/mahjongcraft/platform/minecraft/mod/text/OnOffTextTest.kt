package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證聊天訊息中的狀態文字與切換訊息。 */
class OnOffTextTest {
    @Test
    fun `an enabled state is green and a disabled state is red`() {
        assertEquals(Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_STATE_ON).withStyle(ChatFormatting.GREEN), onOffText(true))
        assertEquals(Component.translatable(MinecraftMessageKeys.AUTOMATIC_CONTROL_STATE_OFF).withStyle(ChatFormatting.RED), onOffText(false))
    }

    @Test
    fun `a toggled message lists the previous state before the current one`() {
        val expected = Component.translatable("prefix")
            .append(Component.translatable("off").withStyle(ChatFormatting.RED))
            .append(Component.literal(" → "))
            .append(Component.translatable("on").withStyle(ChatFormatting.GREEN))

        assertEquals(expected, toggledMessage(prefixKey = "prefix", enabled = true, onKey = "on", offKey = "off"))
    }
}
