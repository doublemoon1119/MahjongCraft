package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.platform.Lighting
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.world.entity.Entity
import org.joml.Quaternionf

/**
 * 依原版物品欄畫生物的步驟畫出任意實體，供原版入口不接受的非生物使用。
 *
 * - 步驟與原版相同：放大並翻轉 Z 軸、套用模型旋轉、設定物品欄打光與相機朝向、關閉陰影後送出繪製，最後恢復打光。
 * - 繪製失敗時同樣送出已寫入的頂點，並恢復陰影、座標轉換與打光。
 * - 各版本原版不同的放大方式與相機朝向見 [scaleLikeEntityPreview] 與 [inventoryCameraOrientation]。
 * - 與原版不同，水平朝向與 tick 進度由呼叫端指定，因為非生物沒有身體朝向可以暫時改寫。
 *
 * @param matrices 座標轉換。返回時恢復成呼叫前的狀態。
 * @param consumers 頂點緩衝，繪製後立即送出。
 * @param x 實體原點的水平位置。
 * @param y 實體原點的垂直位置。
 * @param scale 縮放倍率。
 * @param rotation 放大之後套用的模型旋轉。
 * @param lookRotation 視線的垂直旋轉，用來決定相機朝向；null 時不改變相機朝向。
 * @param entity 要畫的實體。
 * @param yaw 實體的水平朝向。
 * @param partialTick 本幀的 tick 進度。
 */
fun renderEntityLikeInventory(
    matrices: PoseStack,
    consumers: MultiBufferSource.BufferSource,
    x: Float,
    y: Float,
    scale: Float,
    rotation: Quaternionf,
    lookRotation: Quaternionf?,
    entity: Entity,
    yaw: Float,
    partialTick: Float,
) {
    val dispatcher = Minecraft.getInstance().entityRenderDispatcher
    matrices.pushPose()
    try {
        matrices.translate(x.toDouble(), y.toDouble(), 50.0)
        scaleLikeEntityPreview(matrices, scale)
        matrices.mulPose(rotation)
        Lighting.setupForEntityInInventory()
        if (lookRotation != null) dispatcher.overrideCameraOrientation(inventoryCameraOrientation(lookRotation))
        dispatcher.setRenderShadow(false)
        // 原版物品欄同樣以這個方法暫時使用精緻畫質繪製。
        @Suppress("DEPRECATION")
        RenderSystem.runAsFancy {
            dispatcher.render(entity, 0.0, 0.0, 0.0, yaw, partialTick, matrices, consumers, LightTexture.FULL_BRIGHT)
        }
    } finally {
        consumers.endBatch()
        dispatcher.setRenderShadow(true)
        matrices.popPose()
        Lighting.setupFor3DItems()
    }
}
