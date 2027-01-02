package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.model.Model
import net.minecraft.client.renderer.OrderedSubmitNodeCollector
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.feature.ModelFeatureRenderer
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.world.phys.Vec3
import org.joml.Quaternionf

/**
 * 把原版送出的模型改成以指定不透明度繪製的收集器，名字與火焰不送出。
 *
 * @property collector 實際收集內容的收集器。
 * @property alpha 0 到 1 之間的不透明度。
 */
internal class FadedSubmitCollector(
    private val collector: SubmitNodeCollector,
    private val alpha: Float,
) : SubmitNodeCollector,
    OrderedSubmitNodeCollector by FadedOrder(collector, alpha) {
    override fun order(order: Int): OrderedSubmitNodeCollector = FadedOrder(collector.order(order), alpha)
}

/**
 * [FadedSubmitCollector] 中的一個順序。
 *
 * @property collector 這個順序實際的收集器。
 * @property alpha 0 到 1 之間的不透明度。
 */
private class FadedOrder(
    private val collector: OrderedSubmitNodeCollector,
    private val alpha: Float,
) : OrderedSubmitNodeCollector by collector {
    override fun submitNameTag(
        poseStack: PoseStack,
        nameTagAttachment: Vec3?,
        offset: Int,
        name: Component,
        seeThrough: Boolean,
        lightCoords: Int,
        distanceToCameraSq: Double,
        camera: CameraRenderState,
    ) = Unit

    override fun submitFlame(poseStack: PoseStack, renderState: EntityRenderState, rotation: Quaternionf) = Unit

    override fun <S : Any> submitModel(
        model: Model<in S>,
        state: S,
        poseStack: PoseStack,
        renderType: RenderType,
        lightCoords: Int,
        overlayCoords: Int,
        tintedColor: Int,
        sprite: TextureAtlasSprite?,
        outlineColor: Int,
        crumblingOverlay: ModelFeatureRenderer.CrumblingOverlay?,
    ) {
        val texture = renderType.state.textures["Sampler0"]?.location()
        collector.submitModel(
            model,
            state,
            poseStack,
            if (texture == null) renderType else WorldLayers.entityTranslucentCull(texture),
            lightCoords,
            overlayCoords,
            ARGB.color(ARGB.as8BitChannel(alpha), tintedColor),
            sprite,
            outlineColor,
            crumblingOverlay,
        )
    }
}
