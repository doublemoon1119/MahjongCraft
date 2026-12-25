package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongTableStatusEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPages
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.inventory.InventoryMenu

/**
 * 將桌面局況面板平放畫在桌上，內容由 [TableStatusPanelRenderer] 繪製。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 * @property panel 繪製面板的內容。
 */
class MahjongTableStatusEntityRenderer(
    context: EntityRendererProvider.Context,
    private val panel: TableStatusPanelRenderer,
) : EntityRenderer<MahjongTableStatusEntity>(context) {
    override fun render(
        entity: MahjongTableStatusEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        if (!panel.isEnabled) return
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        val camera = entityRenderDispatcher.camera.position
        val pages = TableStatusPages.of(entity.lines, hasObjects = entity.centerEntityIds.isNotEmpty())
        val content = TableStatusPanelContent(
            seats = entity.seats,
            dealerSeat = entity.dealerSeat,
            tableFacing = entity.tableFacing,
            page = pages.pageAt(entity.page),
            remainingCount = pages.remainingCount,
            viewerYaw = TableStatusPanelRenderer.viewerYaw(camera.x - entity.x, camera.z - entity.z),
            turnOpacity = { seat -> entity.turnFade.opacityOf(seat, tickDelta) },
        )
        WorldPanelDeferral.draw(matrices, vertexConsumers) { panelMatrices, panelConsumers ->
            panel.render(content = content, matrices = panelMatrices, consumers = panelConsumers, light = light)
        }
    }

    /** 面板不使用單一 texture。原版規定回傳值不可為空，因此回傳方塊材質圖集。 */
    override fun getTextureLocation(entity: MahjongTableStatusEntity): ResourceLocation = InventoryMenu.BLOCK_ATLAS
}
