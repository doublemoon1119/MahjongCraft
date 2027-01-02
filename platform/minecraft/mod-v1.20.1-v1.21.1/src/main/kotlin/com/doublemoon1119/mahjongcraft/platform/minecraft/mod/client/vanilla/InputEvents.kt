package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.KeyMapping
import net.minecraft.client.gui.components.AbstractWidget

/**
 * 在元件上按下滑鼠按鍵。
 *
 * @param mouseX 滑鼠的水平位置。
 * @param mouseY 滑鼠的垂直位置。
 * @param button 滑鼠按鍵。
 * @return 元件已處理時為 true。
 */
internal fun AbstractWidget.pressMouseButton(mouseX: Double, mouseY: Double, button: Int): Boolean = mouseClicked(mouseX, mouseY, button)

/**
 * 在元件上放開滑鼠按鍵。
 *
 * @param mouseX 滑鼠的水平位置。
 * @param mouseY 滑鼠的垂直位置。
 * @param button 滑鼠按鍵。
 * @return 元件已處理時為 true。
 */
internal fun AbstractWidget.releaseMouseButton(mouseX: Double, mouseY: Double, button: Int): Boolean = mouseReleased(mouseX, mouseY, button)

/**
 * 按下的鍵盤按鍵是否是這個按鍵設定。
 *
 * @param keyCode 按鍵代碼。
 * @param scanCode 鍵盤的掃描碼。
 * @return 相同時為 true。
 */
internal fun KeyMapping.matchesKey(keyCode: Int, scanCode: Int): Boolean = matches(keyCode, scanCode)

/**
 * 按下的滑鼠按鍵是否是這個按鍵設定。
 *
 * @param button 滑鼠按鍵。
 * @return 相同時為 true。
 */
internal fun KeyMapping.matchesMouseButton(button: Int): Boolean = matchesMouse(button)
