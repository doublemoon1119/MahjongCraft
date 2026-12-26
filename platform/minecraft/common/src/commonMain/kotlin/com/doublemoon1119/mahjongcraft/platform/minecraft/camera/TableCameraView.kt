package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

/**
 * 從某個座位看牌桌的角度與畫面比例。
 *
 * @property aspect 畫面寬度除以高度。
 * @property pitchDegrees 往下看的角度。
 * @property sideDegrees 往座位的右手邊繞著桌子偏多少度，負數為左手邊。
 * @property zoom 放大倍率。1 時剛好看得到整張桌子，越大越靠近自己的手牌。
 */
data class TableCameraView(
    val aspect: Double,
    val pitchDegrees: Double = DEFAULT_PITCH,
    val sideDegrees: Double = 0.0,
    val zoom: Double = DEFAULT_ZOOM,
) {
    init {
        require(aspect > 0.0) { "The aspect ratio must be positive" }
        require(pitchDegrees in PITCH_RANGE) { "The pitch must be within $PITCH_RANGE" }
        require(sideDegrees in SIDE_RANGE) { "The side angle must be within $SIDE_RANGE" }
        require(zoom in ZOOM_RANGE) { "The zoom must be within $ZOOM_RANGE" }
    }

    /** 可以使用的範圍與預設值。 */
    companion object {
        /** 往下看的角度範圍。 */
        val PITCH_RANGE: ClosedFloatingPointRange<Double> = 40.0..65.0

        /** 往左右偏的角度範圍。 */
        val SIDE_RANGE: ClosedFloatingPointRange<Double> = -20.0..20.0

        /** 放大倍率的範圍。 */
        val ZOOM_RANGE: ClosedFloatingPointRange<Double> = 0.6..1.6

        /** 預設往下看的角度。 */
        const val DEFAULT_PITCH: Double = 45.0

        /** 預設的放大倍率。 */
        const val DEFAULT_ZOOM: Double = 1.0
    }
}
