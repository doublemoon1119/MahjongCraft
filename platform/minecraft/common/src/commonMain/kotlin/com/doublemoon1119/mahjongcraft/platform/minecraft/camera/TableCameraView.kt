package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

/**
 * 從某個座位看牌桌的角度與畫面比例。
 *
 * @property aspect 畫面寬度除以高度。
 * @property pitchDegrees 往下看的角度。
 * @property zoom 放大倍率。1 時剛好看得到整張桌子，越大越靠近自己的手牌。
 */
data class TableCameraView(
    val aspect: Double,
    val pitchDegrees: Double = DEFAULT_PITCH,
    val zoom: Double = DEFAULT_ZOOM,
) {
    init {
        require(aspect > 0.0) { "The aspect ratio must be positive" }
        require(pitchDegrees in PITCH_RANGE) { "The pitch must be within $PITCH_RANGE" }
        require(zoom in ZOOM_RANGE) { "The zoom must be within $ZOOM_RANGE" }
    }

    /** 可以使用的範圍與預設值。 */
    companion object {
        /** 往下看的角度範圍。 */
        val PITCH_RANGE: ClosedFloatingPointRange<Double> = 40.0..65.0

        /** 放大倍率的範圍。再放大時手牌會沉到桌面下，張數多的規則或較窄的視窗能放大的更少。 */
        val ZOOM_RANGE: ClosedFloatingPointRange<Double> = 0.6..1.3

        /** 預設往下看的角度。 */
        const val DEFAULT_PITCH: Double = 45.0

        /** 預設的放大倍率。 */
        const val DEFAULT_ZOOM: Double = 1.0
    }
}
