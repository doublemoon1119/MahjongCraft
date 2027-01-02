package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.KeyMapping
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.MouseButtonInfo

/**
 * 在畫面或元件上按下滑鼠按鍵。
 *
 * @param mouseX 滑鼠的水平位置。
 * @param mouseY 滑鼠的垂直位置。
 * @param button 滑鼠按鍵。
 * @return 已處理時為 true。
 */
fun GuiEventListener.pressMouseButton(mouseX: Double, mouseY: Double, button: Int): Boolean = mouseClicked(MouseButtonEvent(mouseX, mouseY, MouseButtonInfo(button, 0)), false)

/**
 * 在畫面或元件上放開滑鼠按鍵。
 *
 * @param mouseX 滑鼠的水平位置。
 * @param mouseY 滑鼠的垂直位置。
 * @param button 滑鼠按鍵。
 * @return 已處理時為 true。
 */
fun GuiEventListener.releaseMouseButton(mouseX: Double, mouseY: Double, button: Int): Boolean = mouseReleased(MouseButtonEvent(mouseX, mouseY, MouseButtonInfo(button, 0)))

/**
 * 按下的鍵盤按鍵是否是這個按鍵設定。
 *
 * @param keyCode 按鍵代碼。
 * @param scanCode 鍵盤的掃描碼。
 * @return 相同時為 true。
 */
internal fun KeyMapping.matchesKey(keyCode: Int, scanCode: Int): Boolean = matches(KeyEvent(keyCode, scanCode, 0))

/**
 * 按下的滑鼠按鍵是否是這個按鍵設定。
 *
 * @param button 滑鼠按鍵。
 * @return 相同時為 true。
 */
internal fun KeyMapping.matchesMouseButton(button: Int): Boolean = matchesMouse(MouseButtonEvent(0.0, 0.0, MouseButtonInfo(button, 0)))

/**
 * 在畫面或元件上按下鍵盤按鍵。
 *
 * @param keyCode 按鍵代碼。
 * @param scanCode 鍵盤的掃描碼。
 * @param modifiers 同時按住的輔助鍵。
 * @return 已處理時為 true。
 */
fun GuiEventListener.pressKey(keyCode: Int, scanCode: Int, modifiers: Int): Boolean = keyPressed(KeyEvent(keyCode, scanCode, modifiers))

/** 直接執行按鈕的動作，不播放聲音。 */
fun AbstractButton.pressNow() = onPress(KeyEvent(InputConstants.KEY_RETURN, 0, 0))

/**
 * 鍵盤事件對應的按鍵。
 *
 * @param keyCode 按鍵代碼。
 * @param scanCode 鍵盤的掃描碼。
 * @return 按鍵。
 */
internal fun keyboardKey(keyCode: Int, scanCode: Int): InputConstants.Key = InputConstants.getKey(KeyEvent(keyCode, scanCode, 0))
