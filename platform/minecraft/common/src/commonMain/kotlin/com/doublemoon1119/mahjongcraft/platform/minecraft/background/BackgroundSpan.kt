package com.doublemoon1119.mahjongcraft.platform.minecraft.background

/**
 * 底圖切割後，一塊在單一方向上的範圍。
 *
 * @property start 面板上的起點，從面板的左界或頂端起算。
 * @property end 面板上的終點。
 * @property textureStart 底圖上的起點，0 到 1。
 * @property textureEnd 底圖上的終點，0 到 1。
 */
data class BackgroundSpan(
    val start: Float,
    val end: Float,
    val textureStart: Float,
    val textureEnd: Float,
)
