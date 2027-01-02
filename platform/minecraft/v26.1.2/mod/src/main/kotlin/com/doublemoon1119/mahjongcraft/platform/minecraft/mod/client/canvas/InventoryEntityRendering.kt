package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.FULL_BRIGHT_LIGHT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.scaleLikeEntityPreview
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.world.entity.Entity
import org.joml.Quaternionf

/**
 * 依原版物品欄畫生物的步驟畫出任意實體。
 *
 * - 步驟與原版相同：放大並翻轉 Z 軸、套用模型旋轉、設定相機朝向，不畫陰影。打光由畫布所在的場景決定。
 * - 與原版不同，不把生物的體型縮放改成 1，由呼叫端從 [scale] 扣除。
 *
 * @param state 取出的實體資料。
 * @param x 實體原點的水平位置。
 * @param y 實體原點的垂直位置。
 * @param scale 縮放倍率。
 * @param rotation 放大之後套用的模型旋轉。
 * @param matrices 座標轉換。返回時恢復成呼叫前的狀態。
 */
internal fun WorldCanvas.entityLikeInventory(
    state: EntityRenderState,
    x: Float,
    y: Float,
    scale: Float,
    rotation: Quaternionf,
    matrices: PoseStack,
) {
    matrices.pushPose()
    try {
        matrices.translate(x, y, 50f)
        scaleLikeEntityPreview(matrices, scale)
        matrices.mulPose(rotation)
        val camera = CameraRenderState()
        camera.orientation = Quaternionf().rotateY(Math.PI.toFloat())
        vanilla { Minecraft.getInstance().entityRenderDispatcher.submit(state, camera, 0.0, 0.0, 0.0, matrices, it) }
    } finally {
        matrices.popPose()
    }
}

/**
 * 取出預覽中的實體要畫的資料：最大亮度，沒有陰影與發光外框。
 *
 * @param entity 要畫的實體。
 * @param partialTick 本幀的 tick 進度。
 * @return 取出的資料。
 */
internal fun previewStateOf(entity: Entity, partialTick: Float): EntityRenderState = Minecraft.getInstance().entityRenderDispatcher.extractEntity(entity, partialTick).apply {
    lightCoords = FULL_BRIGHT_LIGHT
    shadowPieces.clear()
    outlineColor = 0
}
