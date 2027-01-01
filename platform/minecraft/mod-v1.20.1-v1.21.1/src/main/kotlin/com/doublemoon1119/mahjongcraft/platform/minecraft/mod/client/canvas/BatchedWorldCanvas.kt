package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource

/**
 * 由使用者決定何時畫進畫面的 [WorldCanvas]。
 *
 * @property buffers 暫存內容的繪製緩衝。
 */
class BatchedWorldCanvas private constructor(val buffers: MultiBufferSource.BufferSource) : WorldCanvas(buffers) {
    /** 把已送出的內容畫進畫面。 */
    fun flush() = buffers.endBatch()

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
