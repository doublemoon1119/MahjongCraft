package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.indicator

/** 繪製組成 [PageIndicator] 的一個矩形。 */
internal fun interface IndicatorRectangle {
    /**
     * 繪製矩形。寬度或高度可能是 0。
     *
     * @param left 左緣。
     * @param right 右緣。
     * @param top 上緣。
     * @param bottom 下緣。
     * @param rgb 顏色。
     * @param alpha 不透明度，0 到 1。
     */
    fun draw(left: Float, right: Float, top: Float, bottom: Float, rgb: Int, alpha: Float)
}
