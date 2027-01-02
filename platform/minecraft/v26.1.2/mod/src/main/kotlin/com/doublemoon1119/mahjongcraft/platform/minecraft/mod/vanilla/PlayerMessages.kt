package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player

/**
 * 把訊息顯示給玩家。用戶端與伺服器都可以呼叫。
 *
 * @param message 訊息。
 * @param aboveHotbar 顯示在快捷欄上方時為 true，顯示在聊天欄時為 false。
 */
fun Player.showMessage(message: Component, aboveHotbar: Boolean) = if (aboveHotbar) sendOverlayMessage(message) else sendSystemMessage(message)
