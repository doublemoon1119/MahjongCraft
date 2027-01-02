package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.KeyMapping

/**
 * 建立本模組的按鍵綁定，在按鍵設定中歸在本模組的分類。
 *
 * @param name 按鍵名稱的語系鍵。
 * @param keyCode 預設的鍵盤按鍵，沒有預設時為 [InputConstants.UNKNOWN] 的值。
 * @return 還沒登記的按鍵綁定。
 */
fun modKeyMapping(name: String, keyCode: Int): KeyMapping = KeyMapping(name, InputConstants.Type.KEYSYM, keyCode, MinecraftClientConfigScreenKeys.KEY_CATEGORY)
