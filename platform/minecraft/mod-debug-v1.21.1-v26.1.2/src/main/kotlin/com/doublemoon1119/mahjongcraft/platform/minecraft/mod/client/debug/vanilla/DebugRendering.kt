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
fun hasRenderedAllTerrain(client: Minecraft): Boolean = client.levelRenderer.hasRenderedAllSections()

/**
 * 設定畫面背景後方的遊戲畫面要不要模糊，打開時使用原版預設的強度。
 *
 * @param client 目前客戶端。
 * @param enabled 是否模糊。
 */
fun setMenuBackgroundBlur(client: Minecraft, enabled: Boolean) {
    client.options.menuBackgroundBlurriness().set(if (enabled) DEFAULT_BLURRINESS else 0)
}

/** 原版預設的模糊強度。 */
private const val DEFAULT_BLURRINESS = 5
