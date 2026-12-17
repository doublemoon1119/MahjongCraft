package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.entity.LivingEntity
import org.joml.Matrix4f
import org.joml.Quaternionf

/**
 * 以原版物品欄預覽玩家的方式畫出生物，讓它的頭與身體朝向指定方向。
 *
 * @param context 繪製環境。
 * @param centerX 生物中心的水平位置。
 * @param feetY 生物腳底的垂直位置。
 * @param scale 縮放倍率。
 * @param lookX 視線方向相對於生物中心的水平位移。
 * @param lookY 視線方向相對於生物中心的垂直位移。
 * @param entity 要畫的生物。
 */
fun renderEntityFollowingLook(
    context: GuiGraphics,
    centerX: Int,
    feetY: Int,
    scale: Int,
    lookX: Float,
    lookY: Float,
    entity: LivingEntity,
) {
    InventoryScreen.renderEntityInInventoryFollowsMouse(context, centerX, feetY, scale, lookX, lookY, entity)
}

/**
 * 物品欄預覽實體時的相機朝向。這個版本的原版直接以視線旋轉的反向作為相機朝向。
 *
 * @param lookRotation 視線的垂直旋轉。不會被修改。
 * @return 相機朝向。
 */
internal fun inventoryCameraOrientation(lookRotation: Quaternionf): Quaternionf = Quaternionf(lookRotation).conjugate()

/**
 * 依這個版本原版物品欄的方式放大座標：三軸放大 [scale] 倍並翻轉 Z 軸。
 *
 * - 這個版本的原版以縮放矩陣乘上座標轉換，法線保持不變。
 * - 不能改用 `PoseStack.scale`：這個版本遇到負的倍數時會算出異常的法線。
 *
 * @param matrices 要放大的座標轉換。
 * @param scale 縮放倍率。
 */
internal fun scaleLikeEntityPreview(matrices: PoseStack, scale: Float) {
    matrices.mulPoseMatrix(Matrix4f().scaling(scale, scale, -scale))
}
