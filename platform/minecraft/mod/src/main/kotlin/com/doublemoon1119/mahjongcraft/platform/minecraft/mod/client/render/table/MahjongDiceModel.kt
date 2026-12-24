package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDicePoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.ModItems
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import org.joml.Quaternionf

/** 畫出一顆骰子，不需要實體，也不需要在世界中。 */
object MahjongDiceModel {
    /** 舊模型由 `10/16 block` 縮放成 `0.125 block` 所需比例。 */
    private const val MODEL_SCALE = 0.2f

    /** 將舊模型實際中心 `Y = 5` 對齊 item renderer 使用的 `Y = 8` 旋轉原點。 */
    private const val MODEL_CENTER_OFFSET_Y = 3.0 / 16.0

    /** 供所有骰子共用的渲染 stack。 */
    private val STACK by lazy { ItemStack(ModItems.MAHJONG_DICE) }

    /**
     * 畫出一顆骰子。
     *
     * @param point 朝上的點數。
     * @param yaw 水平朝向。
     * @param rotation 擲骰動畫中以骰子中心為準的旋轉。靜止時為 null。
     * @param matrices 目前模型矩陣，原點在骰子底面中心。
     * @param vertexConsumers 頂點緩衝。
     * @param light 光照。
     */
    fun render(
        point: MahjongDicePoint,
        yaw: Float,
        rotation: Quaternionf?,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        matrices.pushPose()
        matrices.translate(0.0, MahjongDiceEntity.SIZE / 2.0, 0.0)
        matrices.mulPose(Axis.YP.rotationDegrees(-yaw + 180.0f))
        rotation?.let(matrices::mulPose)
        matrices.mulPose(Axis.XP.rotationDegrees(point.xRotationDegrees))
        matrices.mulPose(Axis.YP.rotationDegrees(point.yRotationDegrees))
        matrices.scale(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE)
        matrices.translate(0.0, MODEL_CENTER_OFFSET_Y, 0.0)
        Minecraft.getInstance().itemRenderer.renderStatic(STACK, ItemDisplayContext.HEAD, light, OverlayTexture.NO_OVERLAY, matrices, vertexConsumers, null, 0)
        matrices.popPose()
    }
}
