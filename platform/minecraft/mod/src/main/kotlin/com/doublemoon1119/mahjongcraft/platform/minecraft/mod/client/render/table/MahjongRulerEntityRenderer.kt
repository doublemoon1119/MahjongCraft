package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRulerEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider

/**
 * 把牌尺畫成半透明的純色長方條，長邊與放置者的視線垂直，依擺法平放或豎放，底面貼齊實體位置。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 */
class MahjongRulerEntityRenderer(
    context: EntityRendererProvider.Context,
) : EntityRenderer<MahjongRulerEntity>(context) {
    override fun render(
        entity: MahjongRulerEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        if (entity.isInvisible) return
        MahjongRulerModel.render(
            color = entity.color,
            posture = entity.posture,
            yaw = entity.yRot,
            matrices = matrices,
            vertexConsumers = vertexConsumers,
            light = light,
        )
    }

    /** 牌尺使用一張純白貼圖，顏色由頂點決定。 */
    override fun getTextureLocation(entity: MahjongRulerEntity): Identifier = MahjongRulerModel.TEXTURE
}
