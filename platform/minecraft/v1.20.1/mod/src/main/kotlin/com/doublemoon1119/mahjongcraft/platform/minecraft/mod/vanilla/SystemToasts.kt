package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.toasts.SystemToast
import net.minecraft.network.chat.Component

/**
 * 在畫面右上角顯示十秒的通知，內容過長時換行。
 *
 * 這個版本不能自訂顯示時間，使用原版顯示十秒的種類。
 *
 * @param client 遊戲用戶端。
 * @param title 標題。
 * @param message 內容。
 */
fun showSystemToast(client: Minecraft, title: Component, message: Component) {
    client.toasts.addToast(SystemToast.multiline(client, SystemToast.SystemToastIds.UNSECURE_SERVER_WARNING, title, message))
}
