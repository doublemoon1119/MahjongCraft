package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.UprightPanelFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.world.inventory.InventoryMenu

/**
 * 在桌面上方以 billboard 呈現整組放大 3D 骰子與合計點數。
 *
 * @param context Minecraft entity renderer 共用資源。
 * @property configStore 控制擲骰結果面板可見性的客戶端設定。
 */
class DiceRollPresentationEntityRenderer(
    context: EntityRendererProvider.Context,
    private val configStore: MahjongClientConfigStore,
) : EntityRenderer<DiceRollPresentationEntity>(context) {
    /** 共用原版 item renderer，讓結果模型與桌面骰子使用相同模型及材質。 */
    private val itemRenderer = context.itemRenderer

    /** 共用原版文字 renderer。 */
    private val textRenderer = context.font

    /** 依絕對遊戲時間繪製結果面板。伺服器尚未確認、結果尚未揭示或已結束時不渲染。 */
    override fun render(
        entity: DiceRollPresentationEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        if (!configStore.current.presentationVisibility.diceResultEnabled) return
        // 滑鼠模式中改在畫面上提示，見 MouseModeDicePopupRenderer。
        if (entity.managedTableId?.let(MouseModeHook::cameraView) != null) return
        val frame = DiceRollPanel.frameOf(entity, tickDelta) ?: return
        val points = entity.points
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        val panelWidth = DiceRollPanel.width(points.size)

        WorldPanelDeferral.draw(matrices, vertexConsumers) { panelMatrices, panelConsumers ->
            panelMatrices.pushPose()
            panelMatrices.mulPose(UprightPanelFacing.rotation(entityRenderDispatcher, entity.getPosition(tickDelta)))
            panelMatrices.scale(-PIXEL_SCALE, -PIXEL_SCALE, PIXEL_SCALE)
            WorldPanelRenderer.drawPanel(
                background = InterfaceBackground.WORLD_DICE,
                left = -panelWidth / 2f,
                top = -DiceRollPanel.PANEL_HEIGHT / 2f,
                right = panelWidth / 2f,
                bottom = DiceRollPanel.PANEL_HEIGHT / 2f,
                color = WorldPanelRenderer.withAlpha(DiceRollPanel.PANEL_RGB, frame.opacity * DiceRollPanel.PANEL_BASE_ALPHA),
                opacity = frame.opacity,
                z = 0f,
                matrices = panelMatrices,
                consumers = panelConsumers,
            )
            DiceRollPanel.renderDice(itemRenderer, points, frame.diceScale, panelMatrices, panelConsumers, light)
            renderTotal(points, frame.opacity, panelMatrices, panelConsumers)
            panelMatrices.popPose()
        }
    }

    /**
     * 在骰子下方置中繪製本地化合計。
     *
     * @param points 依骰子順序排列的點數。
     * @param alpha 文字透明度。
     * @param matrices 目前繪製矩陣。
     * @param consumers 頂點消費者。
     */
    private fun renderTotal(
        points: List<Int>,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val text = DiceRollPanel.totalText(points)
        val x = -textRenderer.width(text) / 2f
        WorldPanelRenderer.drawText(
            renderer = textRenderer,
            text = text,
            x = x,
            y = DiceRollPanel.TOTAL_TEXT_Y,
            color = WorldPanelRenderer.withAlpha(DiceRollPanel.TOTAL_TEXT_RGB, alpha),
            z = TEXT_Z,
            matrices = matrices,
            consumers = consumers,
        )
    }

    /** ItemRenderer 自行解析材質，因此 entity renderer 不提供單一 texture。原版規定回傳值不可為空，因此回傳方塊材質圖集。 */
    override fun getTextureLocation(entity: DiceRollPresentationEntity): Identifier = InventoryMenu.BLOCK_ATLAS

    private companion object {
        /** 將 pixel layout 轉成世界尺寸的 billboard 縮放。 */
        const val PIXEL_SCALE = 0.021f

        /** 文字相對背景向觀看者移動的距離。 */
        const val TEXT_Z = -0.03f
    }
}
