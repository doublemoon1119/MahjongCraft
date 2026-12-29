package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

import net.minecraft.client.Minecraft

/**
 * 鏡頭看得到的地形是否都已經建好網格、可以畫出來。
 *
 * - 讀原版畫面的同一份狀態。Sodium 取代地形繪製時也接手這個判斷。
 *
 * @param client 目前客戶端。
 * @return 沒有等待建立的地形時為 true。
 */
fun hasRenderedAllTerrain(client: Minecraft): Boolean = client.levelRenderer.hasRenderedAllChunks()

/**
 * 設定畫面背景後方的遊戲畫面要不要模糊。這個版本的原版沒有這個效果，不做事。
 *
 * @param client 目前客戶端。
 * @param enabled 是否模糊。
 */
@Suppress("UNUSED_PARAMETER")
fun setMenuBackgroundBlur(client: Minecraft, enabled: Boolean) = Unit
