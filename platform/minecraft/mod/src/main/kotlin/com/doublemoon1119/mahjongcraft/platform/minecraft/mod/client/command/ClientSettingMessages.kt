package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command

import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/**
 * 指令要設定的狀態與目前相同、沒有改變任何設定時的說明。
 *
 * @param settingName 設定項目的名稱。
 * @param enabled 目前的狀態。
 * @return 黃色的說明，狀態以「開啟」亮綠、「關閉」亮紅顯示。
 */
internal fun clientSettingUnchangedMessage(settingName: Component, enabled: Boolean): MutableComponent = clientSettingUnchangedMessage(
    settingName = settingName,
    value = Component.translatable(if (enabled) MinecraftMessageKeys.AUTOMATIC_CONTROL_STATE_ON else MinecraftMessageKeys.AUTOMATIC_CONTROL_STATE_OFF)
        .withStyle(if (enabled) ChatFormatting.GREEN else ChatFormatting.RED),
)

/**
 * 指令要設定的值與目前相同、沒有改變任何設定時的說明。
 *
 * @param settingName 設定項目的名稱。
 * @param value 目前的值。
 * @return 黃色的說明。
 */
internal fun clientSettingUnchangedMessage(settingName: Component, value: Component): MutableComponent = Component
    .translatable(MinecraftMessageKeys.CLIENT_SETTING_UNCHANGED, settingName, value)
    .withStyle(ChatFormatting.YELLOW)
