package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen

/** 現在是否按著 Shift 鍵。 */
fun isShiftHeld(): Boolean = Screen.hasShiftDown()

/** 現在是否按著 Ctrl 鍵。 */
fun isControlHeld(): Boolean = Screen.hasControlDown()

/**
 * 鍵盤上的一個按鍵現在是否按著。
 *
 * @param keyCode 按鍵的代碼。
 */
fun Minecraft.isKeyHeld(keyCode: Int): Boolean = InputConstants.isKeyDown(window.window, keyCode)
