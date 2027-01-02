package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * 在聊天欄顯示只有這個玩家看得到的訊息。
 *
 * @param message 訊息。
 */
fun Minecraft.showInChat(message: Component) = gui.chat.addClientSystemMessage(message)
