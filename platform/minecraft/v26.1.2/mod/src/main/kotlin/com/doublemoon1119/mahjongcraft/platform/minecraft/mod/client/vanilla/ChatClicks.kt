package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.ActiveTextCollector
import net.minecraft.client.gui.components.ChatComponent

/**
 * 聊天欄中這個位置的文字是否可以點擊。
 *
 * @param mouseX 滑鼠的水平位置。
 * @param mouseY 滑鼠的垂直位置。
 * @return 點擊後會觸發動作時為 true。
 */
fun Minecraft.isChatTextClickable(mouseX: Double, mouseY: Double): Boolean {
    val finder = ActiveTextCollector.ClickableStyleFinder(font, mouseX.toInt(), mouseY.toInt())
    gui.chat.captureClickableText(finder, window.guiScaledHeight, gui.guiTicks, ChatComponent.DisplayMode.FOREGROUND)
    return finder.result()?.clickEvent != null
}
