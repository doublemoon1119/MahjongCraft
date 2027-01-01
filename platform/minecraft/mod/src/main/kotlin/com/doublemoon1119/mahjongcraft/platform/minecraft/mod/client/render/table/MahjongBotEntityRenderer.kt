package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.SceneEntityTranslucency
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongBotEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.world.inventory.InventoryMenu
import kotlin.math.PI

/**
 * 沿用標準牌體模型，搭配方塊短手腳呈現麻將機器人，不讀取任何牌局私有狀態。
 *
 * @param context 客戶端 renderer 建立情境。
 */
class MahjongBotEntityRenderer(
    context: EntityRendererProvider.Context,
) : EntityRenderer<MahjongBotEntity>(context) {
    init {
        shadowRadius = SHADOW_RADIUS
    }

    /** 依乘坐關係切換腿部姿勢，依同步序號繪製短暫揮手。 */
    override fun render(
        entity: MahjongBotEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        if (entity.isInvisible) return
        val phase = (entity.uuid.hashCode().toLong() and IDLE_PHASE_MASK).toDouble() / IDLE_PHASE_MASK * (2.0 * PI)
        MahjongBotModel.render(
            faceAssetKey = entity.faceAssetKey,
            yaw = yaw,
            matrices = matrices,
            vertexConsumers = vertexConsumers,
            light = light,
            seated = entity.isPassenger,
            swingProgress = entity.swingProgress(tickDelta),
            idleTime = (entity.tickCount + tickDelta).toDouble() * IDLE_SPEED + phase,
            alpha = SceneEntityTranslucency.alpha(1f),
        )
        // 只剩頭上的名字，半透明時不畫。
        if (!SceneEntityTranslucency.isActive()) super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
    }

    /** 牌體模型從方塊材質圖集選取自己的公開材質。 */
    override fun getTextureLocation(entity: MahjongBotEntity): Identifier = InventoryMenu.BLOCK_ATLAS

    /** 待機動作與陰影。 */
    private companion object {
        /** 待機擺臂每 tick 的相位增量。 */
        const val IDLE_SPEED: Double = 0.045

        /** 身分只用於各角色待機相位，不參與遊戲亂數。 */
        const val IDLE_PHASE_MASK: Long = 0xffffffffL

        /** 地面陰影半徑。 */
        const val SHADOW_RADIUS: Float = 0.3f
    }
}
