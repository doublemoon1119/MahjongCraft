package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionAnimation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionAnimationSpec
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.world.inventory.InventoryMenu

/**
 * 使用既有點棒 item model 呈現面額的 client renderer。面額切換交給 vanilla item model predicate 解析。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 */
class MahjongScoringStickEntityRenderer(
    context: EntityRendererProvider.Context,
) : EntityRenderer<MahjongScoringStickEntity>(context) {
    /** 依 entity yaw 旋轉模型，並讓點棒底面貼齊 entity 位置。 */
    override fun render(
        entity: MahjongScoringStickEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        if (entity.isInvisible) return
        val elapsedAnimationTicks = entity.level().gameTime.toDouble() + tickDelta - entity.animationStartGameTime
        val animationFrame = if (entity.animating) {
            TileMotionAnimation(
                spec = TileMotionAnimationSpec(
                    durationTicks = entity.animationDurationTicks,
                    arcHeight = entity.animationArcHeight,
                    startPoseRotationDegrees = 0.0f,
                    endPoseRotationDegrees = 0.0f,
                ),
            ).frame(elapsedTicks = elapsedAnimationTicks, startOffset = entity.animationStartOffset)
        } else {
            null
        }
        matrices.pushPose()
        if (animationFrame != null) matrices.translate(animationFrame.offset.x, animationFrame.offset.y, animationFrame.offset.z)
        MahjongScoringStickModel.render(
            denomination = entity.denomination,
            yaw = entity.yRot,
            matrices = matrices,
            vertexConsumers = vertexConsumers,
            light = light,
        )
        matrices.popPose()
    }

    /** ItemRenderer 依 model predicate 自行解析材質，因此 entity renderer 不提供單一 texture。原版規定回傳值不可為空，因此回傳方塊材質圖集。 */
    override fun getTextureLocation(entity: MahjongScoringStickEntity): Identifier = InventoryMenu.BLOCK_ATLAS
}
