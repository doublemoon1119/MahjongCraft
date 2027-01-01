package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.indicator

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import kotlin.math.roundToInt

/**
 * 顯示輪到第幾項的指示器：每項一個小圓點，目前這項拉長成金色的長條。
 *
 * 桌上的結算面板與畫面中的換頁共用同一個形狀，只有繪製矩形的方式不同。
 */
internal object PageIndicator {
    /** 圓點的直徑，也是長條的高度。 */
    const val DOT_SIZE: Float = 3f

    /** 長條的長度。 */
    private const val BAR_WIDTH = 12f

    /** 各點之間的間距。 */
    private const val GAP = 3f

    /** 削去的角相對高度的比例。 */
    private const val CORNER_RATIO = 0.25f

    /** 沒輪到的點與長條底色的顏色。 */
    private const val IDLE_RGB = 0xFFFFFF

    /** 沒輪到的點的不透明度。 */
    private const val IDLE_ALPHA = 0.45f

    /** 長條底色的不透明度。 */
    private const val TRACK_ALPHA = 0.25f

    /** 長條填滿部分的顏色，與結算標題的金色相同。 */
    private const val FILL_RGB = 0xFFD45A

    /**
     * 指示器的總寬度。
     *
     * @param count 項目數量。
     * @return 寬度。
     */
    fun width(count: Int): Float = (count - 1) * (DOT_SIZE + GAP) + BAR_WIDTH

    /**
     * 依序交出組成指示器的矩形。
     *
     * @param count 項目數量。
     * @param current 目前的項目，從 0 開始。
     * @param progress 長條填滿的比例，0 到 1。
     * @param left 指示器左界。
     * @param top 指示器上界。
     * @param rectangle 繪製一個矩形。
     */
    fun forEachRectangle(count: Int, current: Int, progress: Float, left: Float, top: Float, rectangle: IndicatorRectangle) {
        var x = left
        repeat(count) { index ->
            if (index == current) {
                rounded(x, x + BAR_WIDTH, top, IDLE_RGB, TRACK_ALPHA, rectangle)
                rounded(x, x + BAR_WIDTH * progress, top, FILL_RGB, 1f, rectangle)
                x += BAR_WIDTH + GAP
            } else {
                rounded(x, x + DOT_SIZE, top, IDLE_RGB, IDLE_ALPHA, rectangle)
                x += DOT_SIZE + GAP
            }
        }
    }

    /**
     * 在畫面上繪製指示器，目前的項目整條填滿。
     *
     * @param context 畫面繪製環境。
     * @param count 項目數量。
     * @param current 目前的項目，從 0 開始。
     * @param left 指示器左界。
     * @param top 指示器上界。
     */
    fun draw(context: GuiCanvas, count: Int, current: Int, left: Float, top: Float) {
        forEachRectangle(count, current, progress = 1f, left, top) { x1, x2, y1, y2, rgb, alpha ->
            // 介面的矩形只接受整數座標，以縮放畫出不到一像素的圓角。
            context.pushPose()
            context.translate(x1, y1)
            context.scale(x2 - x1, y2 - y1)
            context.fill(0, 0, 1, 1, ((alpha * 255).roundToInt() shl 24) or rgb)
            context.popPose()
        }
    }

    /**
     * 交出四角削去的矩形，小尺寸時看起來接近圓點或圓角長條。三塊矩形互不重疊。
     *
     * @param left 左緣。
     * @param right 右緣。
     * @param top 上緣，高度固定為 [DOT_SIZE]。
     * @param rgb 顏色。
     * @param alpha 不透明度。
     * @param rectangle 繪製一個矩形。
     */
    private fun rounded(left: Float, right: Float, top: Float, rgb: Int, alpha: Float, rectangle: IndicatorRectangle) {
        val bottom = top + DOT_SIZE
        val inset = minOf(DOT_SIZE * CORNER_RATIO, (right - left) / 2f)
        rectangle.draw(left, right, top + inset, bottom - inset, rgb, alpha)
        rectangle.draw(left + inset, right - inset, top, top + inset, rgb, alpha)
        rectangle.draw(left + inset, right - inset, bottom - inset, bottom, rgb, alpha)
    }
}
