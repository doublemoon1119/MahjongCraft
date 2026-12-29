package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render

import com.mojang.blaze3d.vertex.VertexConsumer
import kotlin.math.roundToInt

/**
 * 把每個頂點的顏色與不透明度各乘上固定比例後交給原本的緩衝，其他資料原樣傳遞。
 *
 * - 調低亮度畫出較暗的模型。
 * - 調低不透明度並搭配半透明圖層，畫出淡化的模型。
 *
 * @property delegate 原本的頂點緩衝。
 * @property brightness 0 到 1 之間，紅、綠、藍的比例。
 * @property opacity 0 到 1 之間，不透明度的比例。
 */
internal class ColorScalingVertexConsumer(
    private val delegate: VertexConsumer,
    private val brightness: Float = 1f,
    private val opacity: Float = 1f,
) : VertexConsumer {
    override fun vertex(x: Double, y: Double, z: Double): VertexConsumer = apply { delegate.vertex(x, y, z) }

    override fun color(red: Int, green: Int, blue: Int, alpha: Int): VertexConsumer = apply { delegate.color(scaled(red, brightness), scaled(green, brightness), scaled(blue, brightness), scaled(alpha, opacity)) }

    override fun uv(u: Float, v: Float): VertexConsumer = apply { delegate.uv(u, v) }

    override fun overlayCoords(u: Int, v: Int): VertexConsumer = apply { delegate.overlayCoords(u, v) }

    override fun uv2(u: Int, v: Int): VertexConsumer = apply { delegate.uv2(u, v) }

    override fun normal(x: Float, y: Float, z: Float): VertexConsumer = apply { delegate.normal(x, y, z) }

    override fun endVertex() {
        delegate.endVertex()
    }

    override fun defaultColor(red: Int, green: Int, blue: Int, alpha: Int) {
        delegate.defaultColor(scaled(red, brightness), scaled(green, brightness), scaled(blue, brightness), scaled(alpha, opacity))
    }

    override fun unsetDefaultColor() {
        delegate.unsetDefaultColor()
    }

    /**
     * 乘上比例後的顏色分量。
     *
     * @param value 原本 0 到 255 的顏色分量。
     * @param scale 比例。
     * @return 乘上比例後的顏色分量。
     */
    private fun scaled(value: Int, scale: Float): Int = (value * scale).roundToInt().coerceIn(0, MAX_CHANNEL)

    /** 顏色分量的上限。 */
    private companion object {
        /** 0 到 255 的顏色分量上限。 */
        const val MAX_CHANNEL = 255
    }
}
