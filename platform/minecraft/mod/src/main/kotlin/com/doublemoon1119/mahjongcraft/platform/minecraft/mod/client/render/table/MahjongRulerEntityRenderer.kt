package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRulerEntity
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.entity.EntityRendererProvider

/**
 * 把牌尺畫成半透明的純色長方條，長邊與放置者的視線垂直，依擺法平放或豎放，底面貼齊實體位置。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 */
class MahjongRulerEntityRenderer(
    context: EntityRendererProvider.Context,
) : CanvasEntityRenderer<MahjongRulerEntity>(context) {
    override fun draw(
        entity: MahjongRulerEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        canvas: WorldCanvas,
        light: Int,
    ) {
        if (entity.isInvisible) return
        MahjongRulerModel.render(
            color = entity.color,
            posture = entity.posture,
            yaw = entity.yRot,
            matrices = matrices,
            canvas = canvas,
            light = light,
        )
    }
}
