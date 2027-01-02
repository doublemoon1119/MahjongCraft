package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.MouseButtonInfo

/**
 * 直接以左鍵點擊元件，不檢查位置，也不播放聲音。
 *
 * @param mouseX 滑鼠的水平位置。
 * @param mouseY 滑鼠的垂直位置。
 */
fun AbstractWidget.clickNow(mouseX: Double, mouseY: Double) = onClick(MouseButtonEvent(mouseX, mouseY, MouseButtonInfo(0, 0)), false)
