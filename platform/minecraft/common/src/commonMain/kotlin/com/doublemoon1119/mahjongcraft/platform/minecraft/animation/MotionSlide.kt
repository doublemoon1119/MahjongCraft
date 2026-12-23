package com.doublemoon1119.mahjongcraft.platform.minecraft.animation

/**
 * 貼著桌面或在空中平移的整段路線。起點與終點由所屬的 [AnimationStep.PlayMotion] 決定，途中的轉折點都走圓角。
 *
 * - 整段路線是一次移動：出發時加速、抵達前減速，中間維持等速，經過轉折點時不停頓。
 * - 一起移動相同距離的牌使用相同時長時，途中維持固定間距，並同時抵達。
 *
 * @property corners 依序經過的轉折點。直線移動時為空清單。
 */
data class MotionSlide(val corners: List<MotionSlideCorner> = emptyList())
