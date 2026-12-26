package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

/**
 * 滑鼠模式中，結算期間蓋住整個畫面、讓後面的牌桌變暗的暗幕。
 *
 * @property view 目前的鏡頭。
 * @property opacity 調暗的程度，0 為沒有調暗，1 為完全調暗。
 * @property distance 鏡頭離桌子中心多遠。比這更遠的面板也會變暗。
 */
data class MouseModeBackdrop(val view: MouseModeCameraView, val opacity: Float, val distance: Double)
