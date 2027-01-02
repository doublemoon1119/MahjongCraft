package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.TablePropTileEntity
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.item.ItemDisplayContext

/**
 * 使用標準麻將牌模型繪製公開展示副本，不查詢私人手牌或正式牌張的可見性索引。
 *
 * @param context 原生 renderer 建立情境。
 * @property tileFaceRenderer 共用的牌面輔助標籤繪製器。
 */
class TablePropTileEntityRenderer(
    context: EntityRendererProvider.Context,
    private val tileFaceRenderer: MahjongTileFaceRenderer,
) : CanvasEntityRenderer<TablePropTileEntity>(context) {
    /**
     * 將公開副本平放在平台分配的位置，沿用規則指定的整套牌組外觀。
     *
     * @param entity 公開展示實體。
     * @param yaw 原生插值朝向。
     * @param tickDelta 本幀 tick 進度。
     * @param matrices 模型矩陣。
     * @param canvas 繪製環境。
     * @param light 世界光照。
     */
    override fun draw(
        entity: TablePropTileEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        canvas: WorldCanvas,
        light: Int,
    ) {
        if (entity.isInvisible) return
        matrices.pushPose()
        val scale = entity.tileScale.toFloat()
        matrices.scale(scale, scale, scale)
        matrices.mulPose(Axis.YP.rotationDegrees(-entity.yRot + 180f))
        matrices.mulPose(Axis.XP.rotationDegrees(90f))
        matrices.translate(0.0, 0.0, -MahjongTileSize.BASE.depth / 2)
        MahjongTileItemRenderer.renderWithAppearance(
            appearanceId = entity.appearanceId,
            assetKey = entity.assetKey,
            mode = ItemDisplayContext.HEAD,
            matrices = matrices,
            canvas = canvas,
            light = light,
            overlay = OverlayTexture.NO_OVERLAY,
        )
        tileFaceRenderer.renderModelLabels(entity.assetKey, matrices, canvas, light)
        matrices.popPose()
    }
}
