package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/**
 * 聊天訊息中兩種狀態之一的文字，成立時亮綠，不成立時亮紅。
 *
 * @param enabled 狀態是否成立。
 * @param onKey 成立時的翻譯鍵，預設為「開啟」。
 * @param offKey 不成立時的翻譯鍵，預設為「關閉」。
 * @return 帶顏色的文字。
 */
internal fun onOffText(
    enabled: Boolean,
    onKey: String = MinecraftMessageKeys.AUTOMATIC_CONTROL_STATE_ON,
    offKey: String = MinecraftMessageKeys.AUTOMATIC_CONTROL_STATE_OFF,
): MutableComponent = Component.translatable(if (enabled) onKey else offKey).withStyle(if (enabled) ChatFormatting.GREEN else ChatFormatting.RED)

/**
 * 切換狀態後的訊息：說明之後依序列出切換前與切換後的狀態。
 *
 * @param prefixKey 說明的翻譯鍵。
 * @param enabled 切換後的狀態是否成立。
 * @param onKey 成立時的翻譯鍵。
 * @param offKey 不成立時的翻譯鍵。
 * @return 完整的訊息。
 */
internal fun toggledMessage(prefixKey: String, enabled: Boolean, onKey: String, offKey: String): MutableComponent = Component.translatable(prefixKey)
    .append(onOffText(!enabled, onKey, offKey))
    .append(Component.literal(" → "))
    .append(onOffText(enabled, onKey, offKey))
