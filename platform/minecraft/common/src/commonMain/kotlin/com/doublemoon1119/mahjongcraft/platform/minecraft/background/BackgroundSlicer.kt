package com.doublemoon1119.mahjongcraft.platform.minecraft.background

import kotlin.math.ceil

/** 依延展方式把底圖切成多塊，拼滿指定大小的面板。介面與世界中的面板共用。 */
object BackgroundSlicer {
    /**
     * 中央最多重複的總塊數，橫向與縱向的次數相乘。需要更多塊時，中央改為拉伸，避免很小的底圖在一幀產生大量頂點。
     */
    const val MAX_REPEATS: Int = 4096

    /**
     * 切割底圖。
     *
     * @param scaling 延展方式。
     * @param width 面板寬度。
     * @param height 面板高度。
     * @return 拼滿面板、彼此不重疊的各塊。面板沒有面積時為空。
     */
    fun slice(scaling: BackgroundScaling, width: Float, height: Float): List<BackgroundPiece> {
        if (width <= 0f || height <= 0f) return emptyList()
        val (horizontal, vertical) = when (scaling) {
            BackgroundScaling.Stretch -> return listOf(BackgroundPiece(x = stretched(width), y = stretched(height)))
            is BackgroundScaling.Tile ->
                Axis(width, scaling.width, before = 0, after = 0) to Axis(height, scaling.height, before = 0, after = 0)
            is BackgroundScaling.NineSlice ->
                Axis(width, scaling.width, scaling.left, scaling.right) to Axis(height, scaling.height, scaling.top, scaling.bottom)
        }
        val repeated = horizontal.repeats * vertical.repeats <= MAX_REPEATS
        val columns = horizontal.spans(repeated)
        val rows = vertical.spans(repeated)
        return rows.flatMap { y -> columns.map { x -> BackgroundPiece(x = x, y = y) } }
    }

    /**
     * 整段拉伸。
     *
     * @param length 面板在這個方向的長度。
     * @return 唯一的一段。
     */
    private fun stretched(length: Float): BackgroundSpan = BackgroundSpan(start = 0f, end = length, textureStart = 0f, textureEnd = 1f)

    /**
     * 單一方向的切割：前後邊框維持大小，中間重複或拉伸。
     *
     * 面板放不下兩側邊框時，每側最多佔一半，並保留靠外側的部分。
     *
     * @property length 面板在這個方向的長度。
     * @property textureSize 底圖在這個方向的尺寸。
     * @property before 起點側的邊框寬度。
     * @property after 終點側的邊框寬度。
     */
    private class Axis(private val length: Float, private val textureSize: Int, private val before: Int, private val after: Int) {
        /** 起點側實際畫出的邊框寬度。 */
        private val shownBefore = minOf(before.toFloat(), length / 2f)

        /** 終點側實際畫出的邊框寬度。 */
        private val shownAfter = minOf(after.toFloat(), length / 2f)

        /** 中央結束的位置。 */
        private val centreEnd = length - shownAfter

        /** 底圖中央的尺寸。 */
        private val unit = textureSize - before - after

        /** 中央以原尺寸鋪滿需要的次數。 */
        val repeats: Float = ceil((centreEnd - shownBefore) / unit)

        /**
         * 切割這個方向。
         *
         * @param repeated 中央是否重複，最後一次放不下時裁掉。false 時拉伸成一段。
         * @return 由起點到終點相連的各段。
         */
        fun spans(repeated: Boolean): List<BackgroundSpan> = buildList {
            val textureStart = before.toFloat() / textureSize
            if (shownBefore > 0f) add(BackgroundSpan(start = 0f, end = shownBefore, textureStart = 0f, textureEnd = shownBefore / textureSize))
            if (repeated) {
                repeat(repeats.toInt()) { index ->
                    val start = shownBefore + index * unit
                    val end = minOf(start + unit, centreEnd)
                    add(BackgroundSpan(start = start, end = end, textureStart = textureStart, textureEnd = (before + (end - start)) / textureSize))
                }
            } else if (centreEnd > shownBefore) {
                add(BackgroundSpan(start = shownBefore, end = centreEnd, textureStart = textureStart, textureEnd = (before + unit).toFloat() / textureSize))
            }
            if (shownAfter > 0f) add(BackgroundSpan(start = centreEnd, end = length, textureStart = 1f - shownAfter / textureSize, textureEnd = 1f))
        }
    }
}
