package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.toasts.SystemToast
import net.minecraft.network.chat.Component

/** 本模組的通知使用自己的識別值，不與原版的通知互相取代。顯示十秒。 */
private val TOAST_ID = SystemToast.SystemToastId(10_000L)

/**
 * 在畫面右上角顯示十秒的通知，內容過長時換行。
 *
 * @param client 遊戲用戶端。
 * @param title 標題。
 * @param message 內容。
 */
fun showSystemToast(client: Minecraft, title: Component, message: Component) {
    client.toastManager.addToast(SystemToast.multiline(client, TOAST_ID, title, message))
}
