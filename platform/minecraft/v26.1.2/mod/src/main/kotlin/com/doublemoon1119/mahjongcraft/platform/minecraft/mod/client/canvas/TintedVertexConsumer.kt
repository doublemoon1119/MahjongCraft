package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.util.ARGB

/**
 * 把每個頂點的顏色乘上固定的顏色後交給原本的緩衝，其他資料原樣傳遞。
 *
 * @property delegate 原本的頂點緩衝。
 * @property tint 要乘上的 ARGB 顏色。
 */
internal class TintedVertexConsumer(private val delegate: VertexConsumer, private val tint: Int) : VertexConsumer {
    override fun addVertex(x: Float, y: Float, z: Float): VertexConsumer = apply { delegate.addVertex(x, y, z) }

    override fun setColor(red: Int, green: Int, blue: Int, alpha: Int): VertexConsumer = setColor(ARGB.color(alpha, red, green, blue))

    override fun setColor(color: Int): VertexConsumer = apply { delegate.setColor(ARGB.multiply(color, tint)) }

    override fun setUv(u: Float, v: Float): VertexConsumer = apply { delegate.setUv(u, v) }

    override fun setUv1(u: Int, v: Int): VertexConsumer = apply { delegate.setUv1(u, v) }

    override fun setUv2(u: Int, v: Int): VertexConsumer = apply { delegate.setUv2(u, v) }

    override fun setNormal(x: Float, y: Float, z: Float): VertexConsumer = apply { delegate.setNormal(x, y, z) }

    override fun setLineWidth(width: Float): VertexConsumer = apply { delegate.setLineWidth(width) }
}
