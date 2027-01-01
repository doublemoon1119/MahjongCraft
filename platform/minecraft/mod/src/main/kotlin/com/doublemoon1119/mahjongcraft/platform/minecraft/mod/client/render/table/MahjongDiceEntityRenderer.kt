package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceRollAnimation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.world.inventory.InventoryMenu
import org.joml.Quaternionf

/**
 * 使用單一骰子 item model 呈現指定朝上點數的 client renderer。
 *
 * @param context Minecraft entity renderer 共用資源。
 */
class MahjongDiceEntityRenderer(
    context: EntityRendererProvider.Context,
) : EntityRenderer<MahjongDiceEntity>(context) {
    /** 依 entity yaw 與點數姿態旋轉模型，並讓骰子底面貼齊 entity 位置。伺服器尚未確認的遊戲管理骰子不繪製。 */
    override fun render(
        entity: MahjongDiceEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        if (!entity.displayable) return
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        // 沿用 vanilla Entity.isInvisible 當作「擲骰動畫尚未輪到、先隱形等待」的開關（骰子現在一
        // 生成就存在於世界，等 MahjongDiceEntity.startRoll 排定的動畫佇列 Wait step 到期才解除隱形，
        // 不再像過去那樣延後到真正該投擲的那一刻才生成 entity）；EntityRenderDispatcher 本身只用這個
        // 旗標控制陰影／除錯 hitbox，不會自動幫自訂 renderer 跳過 render()，理由同 MahjongTileEntityRenderer。
        if (entity.isInvisible) return
        val animationFrame = if (entity.rolling) {
            ROLL_ANIMATION.frame(
                seed = entity.animationSeed,
                elapsedTicks = entity.level().gameTime.toDouble() + tickDelta - entity.animationStartGameTime,
                startOffset = entity.animationStartOffset,
            )
        } else {
            null
        }
        matrices.pushPose()
        if (animationFrame != null) {
            matrices.translate(animationFrame.offset.x, animationFrame.offset.y, animationFrame.offset.z)
        }
        MahjongDiceModel.render(
            point = entity.point,
            yaw = entity.yRot,
            rotation = animationFrame?.rotation?.let { Quaternionf(it.x.toFloat(), it.y.toFloat(), it.z.toFloat(), it.w.toFloat()) },
            matrices = matrices,
            vertexConsumers = vertexConsumers,
            light = light,
        )
        matrices.popPose()
    }

    /** ItemRenderer 自行解析材質，因此 entity renderer 不提供單一 texture。原版規定回傳值不可為空，因此回傳方塊材質圖集。 */
    override fun getTextureLocation(entity: MahjongDiceEntity): Identifier = InventoryMenu.BLOCK_ATLAS

    companion object {
        /** 所有骰子共用的確定性動畫計算器。 */
        private val ROLL_ANIMATION = DiceRollAnimation()
    }
}
