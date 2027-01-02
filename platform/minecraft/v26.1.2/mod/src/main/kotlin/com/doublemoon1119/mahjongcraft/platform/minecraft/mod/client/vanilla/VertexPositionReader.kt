package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.vertex.VertexConsumer

/**
 * 只取得頂點位置、不繪製任何內容的頂點接收者。
 *
 * @property onVertex 收到一個頂點時以轉換後的 x、y、z 呼叫。
 */
internal class VertexPositionReader(private val onVertex: (Float, Float, Float) -> Unit) : VertexConsumer {
    override fun addVertex(x: Float, y: Float, z: Float): VertexConsumer = apply { onVertex(x, y, z) }

    override fun setColor(red: Int, green: Int, blue: Int, alpha: Int): VertexConsumer = this

    override fun setColor(color: Int): VertexConsumer = this

    override fun setUv(u: Float, v: Float): VertexConsumer = this

    override fun setUv1(u: Int, v: Int): VertexConsumer = this

    override fun setUv2(u: Int, v: Int): VertexConsumer = this

    override fun setNormal(x: Float, y: Float, z: Float): VertexConsumer = this

    override fun setLineWidth(width: Float): VertexConsumer = this
}
