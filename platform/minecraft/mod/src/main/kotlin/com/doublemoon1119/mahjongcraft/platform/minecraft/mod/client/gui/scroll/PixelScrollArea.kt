package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll

/** 位置在繪製時才決定的像素捲動區，例如高度隨內容改變的卡片。 */
internal data class PixelScrollArea(override val contentTop: Int, override val contentHeight: Int) : PixelScrollViewport
