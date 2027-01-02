package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.begin
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.buildOrThrow
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.client.renderer.MultiBufferSource

/**
 * 由使用者決定何時畫進畫面的 [WorldCanvas]。
 *
 * @property buffers 暫存內容的繪製緩衝。
 */
class BatchedWorldCanvas private constructor(val buffers: MultiBufferSource.BufferSource) : WorldCanvas(buffers) {
    /** 把已送出的內容畫進畫面。 */
    fun flush() = buffers.endBatch()

    /**
     * 立即畫出單色四邊形，不被先前的內容擋住，正反兩面都看得到。
     *
     * @param draw 依序寫入位置與顏色。位置已套用座標轉換。
     */
    fun overlayQuads(draw: (VertexConsumer) -> Unit) {
        RenderSystem.disableDepthTest()
        RenderSystem.disableCull()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)
        try {
            val buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
            draw(buffer)
            BufferUploader.drawWithShader(buffer.buildOrThrow())
        } finally {
            RenderSystem.enableCull()
            RenderSystem.enableDepthTest()
        }
    }

    /** 建立 [BatchedWorldCanvas]。 */
    companion object {
        /** 使用遊戲共用的繪製緩衝。 */
        fun shared(): BatchedWorldCanvas = BatchedWorldCanvas(Minecraft.getInstance().renderBuffers().bufferSource())

        /**
         * 使用自己的繪製緩衝，不受遊戲其他繪製影響。
         *
         * @param capacity 緩衝起始的位元組數。
         */
        fun separate(capacity: Int): BatchedWorldCanvas = BatchedWorldCanvas(immediateBuffers(capacity))
    }
}
