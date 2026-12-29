package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.vertex.VertexConsumer

/**
 * 只取得頂點位置、不繪製任何內容的頂點接收者。
 *
 * @property onVertex 收到一個頂點時以轉換後的 x、y、z 呼叫。
 */
internal class VertexPositionReader(private val onVertex: (Float, Float, Float) -> Unit) : VertexConsumer {
    override fun vertex(x: Double, y: Double, z: Double): VertexConsumer = apply { onVertex(x.toFloat(), y.toFloat(), z.toFloat()) }

    override fun color(red: Int, green: Int, blue: Int, alpha: Int): VertexConsumer = this

    override fun uv(u: Float, v: Float): VertexConsumer = this

    override fun overlayCoords(u: Int, v: Int): VertexConsumer = this

    override fun uv2(u: Int, v: Int): VertexConsumer = this

    override fun normal(x: Float, y: Float, z: Float): VertexConsumer = this

    override fun endVertex() = Unit

    override fun defaultColor(red: Int, green: Int, blue: Int, alpha: Int) = Unit

    override fun unsetDefaultColor() = Unit
}
