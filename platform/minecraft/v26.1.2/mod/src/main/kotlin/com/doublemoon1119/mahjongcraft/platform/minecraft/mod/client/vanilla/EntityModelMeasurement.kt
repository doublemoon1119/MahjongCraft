package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.vertex.ByteBufferBuilder
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.SubmitNodeStorage
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.world.entity.Entity
import kotlin.math.abs

/**
 * 量出實體的模型實際畫到多高。模型可以比實體的碰撞箱高或矮。
 *
 * - 走一次實體的繪製流程，只讀取頂點位置，不畫出任何內容。
 * - 陰影不列入。
 * - 只看離中心 [halfWidth] 以內的部分，張開的翅膀等不影響結果。
 *
 * @param entity 要量的實體。
 * @param halfWidth 左右各看多寬，單位為格。
 * @return 腳底到最高點的高度，單位為格。這個範圍內沒有畫出東西時為 null。
 */
fun measureEntityModelHeight(entity: Entity, halfWidth: Float): Float? {
    var highest: Float? = null
    val client = Minecraft.getInstance()
    ByteBufferBuilder(MEASUREMENT_BUFFER_CAPACITY).use { unused ->
        val buffers = MeasuringBuffers(unused) { x, y, _ -> if (abs(x) <= halfWidth) highest = maxOf(highest ?: y, y) }
        val storage = SubmitNodeStorage()
        val features = FeatureRenderDispatcher(
            storage,
            client.modelManager,
            buffers,
            client.atlasManager,
            client.renderBuffers().outlineBufferSource(),
            client.renderBuffers().crumblingBufferSource(),
            client.font,
            client.gameRenderer.gameRenderState,
        )
        val state = client.entityRenderDispatcher.extractEntity(entity, 0f)
        state.lightCoords = FULL_BRIGHT_LIGHT
        state.shadowPieces.clear()
        state.outlineColor = 0
        try {
            client.entityRenderDispatcher.submit(state, CameraRenderState(), 0.0, 0.0, 0.0, PoseStack(), storage)
            features.renderAllFeatures()
        } finally {
            features.clearSubmitNodes()
            features.close()
        }
    }
    return highest
}

/** 測量用緩衝的位元組數。不寫入任何內容，只為了建立原版的緩衝。 */
private const val MEASUREMENT_BUFFER_CAPACITY = 256

/**
 * 只讀取頂點位置的繪製緩衝。
 *
 * @param unused 原版建立緩衝需要的記憶體。
 * @property onVertex 收到一個頂點時以轉換後的 x、y、z 呼叫。
 */
private class MeasuringBuffers(
    unused: ByteBufferBuilder,
    private val onVertex: (Float, Float, Float) -> Unit,
) : MultiBufferSource.BufferSource(unused, LinkedHashMap()) {
    // 附魔光效會把兩個頂點接收者合併使用，同一個不能重複，所以每次都給新的。
    override fun getBuffer(renderType: RenderType): VertexConsumer = VertexPositionReader(onVertex)
}
