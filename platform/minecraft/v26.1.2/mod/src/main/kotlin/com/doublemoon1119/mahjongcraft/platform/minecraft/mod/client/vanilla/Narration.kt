package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * 開啟朗讀功能時，立即朗讀一段文字。
 *
 * @param text 要朗讀的文字。
 */
fun Minecraft.narrateNow(text: Component) = narrator.saySystemNow(text)
