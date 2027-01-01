package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.world.inventory.InventoryMenu

/**
 * 從單一桌級 entity 在各固定座位頭頂後方繪製雙面公開資訊。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 * @property panel 繪製各座位的面板。
 */
class MahjongPlayerInfoEntityRenderer(
    context: EntityRendererProvider.Context,
    private val panel: PlayerInfoPanelRenderer,
) : EntityRenderer<MahjongPlayerInfoEntity>(context) {
    override fun render(
        entity: MahjongPlayerInfoEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        if (!panel.isEnabled) return
        if (entity.isInvisible || panel.isReplacedAt(entity.managedTableId)) return
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        val content = PlayerInfoPanelContent(
            players = entity.players,
            dealerPlayerId = entity.dealerPlayerId,
            tableFacing = entity.tableFacing,
            tableId = entity.managedTableId,
            scoreChanges = entity.scoreChanges,
            gameTime = entity.level().gameTime,
        )
        WorldPanelDeferral.draw(matrices, vertexConsumers) { panelMatrices, panelConsumers ->
            panel.render(content = content, matrices = panelMatrices, consumers = panelConsumers)
        }
    }

    /** 繪製不使用單一材質。原版規定回傳值不可為空，因此回傳方塊材質圖集。 */
    override fun getTextureLocation(entity: MahjongPlayerInfoEntity): Identifier = InventoryMenu.BLOCK_ATLAS
}
