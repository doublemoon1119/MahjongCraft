package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.SubmitNodeStorage
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher

/**
 * 依呼叫的先後寫進繪製緩衝的內容，由使用者決定何時畫進畫面。
 *
 * 物品、實體等原版內容使用自己的收集器，收集後馬上寫進同一個緩衝，不與遊戲正在收集的世界內容混在一起。
 *
 * @property buffers 繪製緩衝。
 */
internal class ImmediateWorldSink(private val buffers: MultiBufferSource.BufferSource) : WorldSink {
    /** 收集一項原版內容。 */
    private val storage by lazy(LazyThreadSafetyMode.NONE) { SubmitNodeStorage() }

    /** 把收集到的原版內容寫進 [buffers]。 */
    private val features by lazy(LazyThreadSafetyMode.NONE) {
        val client = Minecraft.getInstance()
        FeatureRenderDispatcher(
            storage,
            client.modelManager,
            buffers,
            client.atlasManager,
            client.renderBuffers().outlineBufferSource(),
            client.renderBuffers().crumblingBufferSource(),
            client.font,
            client.gameRenderer.gameRenderState,
        )
    }

    override fun geometry(matrices: PoseStack, layer: WorldLayer, draw: (PoseStack.Pose, VertexConsumer) -> Unit) = draw(matrices.last(), buffers.getBuffer(layer))

    override fun text(matrices: PoseStack, line: WorldText) {
        val font = Minecraft.getInstance().font
        val pose = matrices.last().pose()
        if (line.outlineColor == 0) {
            font.drawInBatch(line.text, line.x, line.y, line.color, false, pose, buffers, Font.DisplayMode.NORMAL, 0, line.light)
        } else {
            font.drawInBatch8xOutline(line.text, line.x, line.y, line.color, line.outlineColor, pose, buffers, line.light)
        }
    }

    override fun vanilla(submit: (SubmitNodeCollector) -> Unit) {
        try {
            submit(storage)
            features.renderAllFeatures()
        } finally {
            features.clearSubmitNodes()
        }
    }

    /** 把已寫入的內容畫進畫面。 */
    fun flush() = buffers.endBatch()
}
