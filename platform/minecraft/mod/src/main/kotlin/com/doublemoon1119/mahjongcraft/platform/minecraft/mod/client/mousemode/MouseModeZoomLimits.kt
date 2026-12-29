package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController.HandSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeZoomLimit

/** 手牌不會沉到桌面下的最大放大倍率。條件不變時沿用上次的結果。 */
internal class MouseModeZoomLimits {
    /** 上一次的條件與結果。 */
    private var last: Pair<Source, Double>? = null

    /**
     * 最多能放大到的倍率。
     *
     * @param aspect 畫面寬度除以高度。
     * @param pitchDegrees 鏡頭往下看的角度。
     * @param tiltDegrees 手牌往後傾斜的角度。
     * @param hand 手牌佔的大小。
     * @return 放大倍率。
     */
    fun of(aspect: Double, pitchDegrees: Double, tiltDegrees: Double, hand: HandSize): Double {
        val source = Source(aspect, pitchDegrees, tiltDegrees, hand)
        last?.let { (used, limit) -> if (used == source) return limit }
        return MouseModeZoomLimit.of(
            aspect = aspect,
            pitchDegrees = pitchDegrees,
            tiltDegrees = tiltDegrees,
            handWidth = hand.width,
            tileSize = hand.tileSize,
        ).also { last = source to it }
    }

    /**
     * 決定最大放大倍率的條件。
     *
     * @property aspect 畫面寬度除以高度。
     * @property pitchDegrees 鏡頭往下看的角度。
     * @property tiltDegrees 手牌往後傾斜的角度。
     * @property hand 手牌佔的大小。
     */
    private data class Source(val aspect: Double, val pitchDegrees: Double, val tiltDegrees: Double, val hand: HandSize)
}
