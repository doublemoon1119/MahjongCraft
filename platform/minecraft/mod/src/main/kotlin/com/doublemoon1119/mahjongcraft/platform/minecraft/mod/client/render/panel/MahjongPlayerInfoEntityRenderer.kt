package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.entity.EntityRendererProvider

/**
 * 從單一桌級 entity 在各固定座位頭頂後方繪製雙面公開資訊。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 * @property panel 繪製各座位的面板。
 */
class MahjongPlayerInfoEntityRenderer(
    context: EntityRendererProvider.Context,
    private val panel: PlayerInfoPanelRenderer,
) : CanvasEntityRenderer<MahjongPlayerInfoEntity>(context) {
    override fun draw(
        entity: MahjongPlayerInfoEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        canvas: WorldCanvas,
        light: Int,
    ) {
        if (!panel.isEnabled) return
        if (entity.isInvisible || panel.isReplacedAt(entity.managedTableId)) return
        val content = PlayerInfoPanelContent(
            players = entity.players,
            dealerPlayerId = entity.dealerPlayerId,
            tableFacing = entity.tableFacing,
            tableId = entity.managedTableId,
            scoreChanges = entity.scoreChanges,
            gameTime = entity.level().gameTime,
        )
        WorldPanelDeferral.draw(matrices, canvas) { panelMatrices, panelCanvas ->
            panel.render(content = content, matrices = panelMatrices, canvas = panelCanvas)
        }
    }
}
