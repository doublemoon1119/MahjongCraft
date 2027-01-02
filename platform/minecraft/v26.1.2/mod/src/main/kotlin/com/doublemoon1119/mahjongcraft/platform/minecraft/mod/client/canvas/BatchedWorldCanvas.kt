package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.vertex.BufferBuilder
import com.mojang.blaze3d.vertex.ByteBufferBuilder
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType

/**
 * 由使用者決定何時畫進畫面的 [WorldCanvas]。
 *
 * @property immediate 暫存內容的地方。
 */
class BatchedWorldCanvas private constructor(private val immediate: ImmediateWorldSink) : WorldCanvas(immediate) {
    /** 把已送出的內容畫進畫面。 */
    fun flush() = immediate.flush()

    /**
     * 立即畫出單色四邊形，不被先前的內容擋住，正反兩面都看得到。
     *
     * @param draw 依序寫入位置與顏色。位置已套用座標轉換。
     */
    fun overlayQuads(draw: (VertexConsumer) -> Unit) {
        val buffer = BufferBuilder(overlayBuffer, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
        draw(buffer)
        OVERLAY_LAYER.draw(buffer.buildOrThrow())
    }

    /** 建立 [BatchedWorldCanvas]。 */
    companion object {
        /** [overlayQuads] 使用的緩衝起始的位元組數。 */
        private const val OVERLAY_BUFFER_CAPACITY = 1024

        /** [overlayQuads] 使用的緩衝，每次畫完即清空。 */
        private val overlayBuffer by lazy(LazyThreadSafetyMode.NONE) { ByteBufferBuilder(OVERLAY_BUFFER_CAPACITY) }

        /** [overlayQuads] 的繪製方式。 */
        private val OVERLAY_LAYER: RenderType = RenderType.create("mahjongcraft_overlay", RenderSetup.builder(CanvasPipelines.OVERLAY).createRenderSetup())

        /** 使用遊戲共用的繪製緩衝。遊戲只有一份，所以也只建立一次。 */
        private val shared by lazy(LazyThreadSafetyMode.NONE) { BatchedWorldCanvas(ImmediateWorldSink(Minecraft.getInstance().renderBuffers().bufferSource())) }

        /** 使用遊戲共用的繪製緩衝。 */
        fun shared(): BatchedWorldCanvas = shared

        /**
         * 使用自己的繪製緩衝，不受遊戲其他繪製影響。換繪製方式時先畫出前一種，所以依送出的順序繪製。
         *
         * @param capacity 緩衝起始的位元組數。
         */
        fun separate(capacity: Int): BatchedWorldCanvas = BatchedWorldCanvas(ImmediateWorldSink(MultiBufferSource.immediate(ByteBufferBuilder(capacity))))
    }
}
