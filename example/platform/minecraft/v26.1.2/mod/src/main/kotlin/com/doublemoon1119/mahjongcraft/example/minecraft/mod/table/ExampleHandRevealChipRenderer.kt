package com.doublemoon1119.mahjongcraft.example.minecraft.mod.table

import com.doublemoon1119.mahjongcraft.example.minecraft.presentation.ExampleTablePropDefinitions
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.block.model.BlockDisplayContext
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.level.block.Blocks

/**
 * 使用原版金色方塊模型繪製範例攤牌籌碼。
 *
 * @param context 原生 renderer 建立情境。
 */
class ExampleHandRevealChipRenderer(
    context: EntityRendererProvider.Context,
) : EntityRenderer<ExampleHandRevealChipEntity, ExampleHandRevealChipRenderState>(context) {
    /** 原版方塊模型的選取方式。 */
    private val blockModelResolver = context.blockModelResolver

    override fun createRenderState(): ExampleHandRevealChipRenderState = ExampleHandRevealChipRenderState()

    /** 記下籌碼的朝向與方塊模型。 */
    override fun extractRenderState(entity: ExampleHandRevealChipEntity, state: ExampleHandRevealChipRenderState, partialTicks: Float) {
        super.extractRenderState(entity, state, partialTicks)
        state.yaw = entity.yRot
        blockModelResolver.update(state.block, Blocks.GOLD_BLOCK.defaultBlockState(), DISPLAY_CONTEXT)
    }

    /** 依平台給定的位置與水平角度繪製小型金色籌碼。 */
    override fun submit(state: ExampleHandRevealChipRenderState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
        poseStack.pushPose()
        poseStack.mulPose(Axis.YP.rotationDegrees(-state.yaw))
        val dimensions = ExampleTablePropDefinitions.HAND_REVEAL_CHIP.dimensions
        poseStack.scale(dimensions.width.toFloat(), dimensions.height.toFloat(), dimensions.depth.toFloat())
        poseStack.translate(-0.5, 0.0, -0.5)
        state.block.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor)
        poseStack.popPose()
        super.submit(state, poseStack, collector, camera)
    }

    private companion object {
        /** 方塊模型的顯示方式，不套用額外的變換。 */
        val DISPLAY_CONTEXT: BlockDisplayContext = BlockDisplayContext.create()
    }
}
