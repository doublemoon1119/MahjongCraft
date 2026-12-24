package com.doublemoon1119.mahjongcraft.platform.minecraft.background

/**
 * 底圖切割後的一塊，把底圖的一個範圍畫到面板的一個範圍。
 *
 * @property x 水平方向的範圍。
 * @property y 垂直方向的範圍。
 */
data class BackgroundPiece(val x: BackgroundSpan, val y: BackgroundSpan)
