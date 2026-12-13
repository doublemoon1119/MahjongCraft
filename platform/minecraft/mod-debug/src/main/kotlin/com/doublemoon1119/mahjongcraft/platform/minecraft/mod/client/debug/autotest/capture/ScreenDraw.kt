package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

/**
 * 一次實際的畫面繪製。
 *
 * @property screen 畫面物件。
 * @property foreground 畫的時候它是不是目前的（最上層的）畫面；被載入器推到背景圖層的畫面為 false。
 */
internal class ScreenDraw(val screen: Any, val foreground: Boolean)
