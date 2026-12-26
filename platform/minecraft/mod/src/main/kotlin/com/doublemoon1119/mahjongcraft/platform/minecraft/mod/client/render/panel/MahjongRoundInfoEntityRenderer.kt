package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.UprightPanelFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongRoundInfoEntity
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.inventory.InventoryMenu

/**
 * 將桌面中央的局況資訊畫成面向攝影機的文字面板。
 *
 * - [MahjongRoundInfoEntity.lines] 只提供局況行 ID 與帶型別的參數，由 [RoundInfoPanelRenderer] 組成文字並繪製。
 * - [MahjongRoundInfoEntity.offlinePaused] 為 true 時在最後加上一行離線暫停提示，「暫停中」以紅色顯示。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 * @property panel 繪製面板的內容。
 */
class MahjongRoundInfoEntityRenderer(
    context: EntityRendererProvider.Context,
    private val panel: RoundInfoPanelRenderer,
) : EntityRenderer<MahjongRoundInfoEntity>(context) {
    override fun render(
        entity: MahjongRoundInfoEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        if (!panel.isEnabled) return
        if (entity.isInvisible || panel.isReplacedAt(entity.managedTableId)) return
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        val lines = entity.lines
        val offlinePaused = entity.offlinePaused
        val facing = UprightPanelFacing.rotation(entityRenderDispatcher, entity.getPosition(tickDelta))
        WorldPanelDeferral.draw(matrices, vertexConsumers) { panelMatrices, panelConsumers ->
            panel.render(
                lines = lines,
                offlinePaused = offlinePaused,
                facing = facing,
                matrices = panelMatrices,
                consumers = panelConsumers,
                light = light,
            )
        }
    }

    /** 純文字顯示，不提供單一 texture。原版規定回傳值不可為空，因此回傳方塊材質圖集。 */
    override fun getTextureLocation(entity: MahjongRoundInfoEntity): ResourceLocation = InventoryMenu.BLOCK_ATLAS
}
