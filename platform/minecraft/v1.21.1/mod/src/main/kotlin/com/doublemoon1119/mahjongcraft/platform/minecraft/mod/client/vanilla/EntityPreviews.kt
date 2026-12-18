package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Pose
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * 以原版物品欄預覽生物的步驟畫出直立的生物，腳底落在 [feetY]。朝向沿用生物目前的角度，由呼叫端事先設定。
 *
 * - 與原版跟隨游標的預覽不同，模型不隨游標上下傾斜，相機朝向也保持水平。
 * - 裁切框依站立時的高度計算，比生物大一圈，不會切掉轉動中的頭與手。
 *
 * @param context 繪製環境。
 * @param centerX 生物中心的水平位置。
 * @param feetY 生物腳底的垂直位置。
 * @param scale 縮放倍率。
 * @param entity 要畫的生物。
 */
fun renderLivingEntityUpright(
    context: GuiGraphics,
    centerX: Int,
    feetY: Int,
    scale: Int,
    entity: LivingEntity,
) {
    val height = entity.getDimensions(Pose.STANDING).height() * scale
    val halfExtent = ceil(height).toInt()
    val boxCenterY = (feetY - height / 2).roundToInt()
    context.enableScissor(centerX - halfExtent, boxCenterY - halfExtent, centerX + halfExtent, boxCenterY + halfExtent)
    try {
        InventoryScreen.renderEntityInInventory(
            context,
            centerX.toFloat(),
            feetY.toFloat(),
            scale / entity.scale,
            Vector3f(),
            Quaternionf().rotateZ(Math.PI.toFloat()),
            Quaternionf(),
            entity,
        )
    } finally {
        context.disableScissor()
    }
}

/**
 * 物品欄預覽實體時的相機朝向。這個版本的原版以視線旋轉的反向再轉半圈作為相機朝向。
 *
 * @param lookRotation 視線的垂直旋轉。不會被修改。
 * @return 相機朝向。
 */
internal fun inventoryCameraOrientation(lookRotation: Quaternionf): Quaternionf = lookRotation.conjugate(Quaternionf()).rotateY(Math.PI.toFloat())

/**
 * 依這個版本原版物品欄的方式放大座標：三軸放大 [scale] 倍並翻轉 Z 軸。
 *
 * - 這個版本的原版以 `PoseStack.scale` 放大，法線維持單位長度。
 * - 不能改以縮放矩陣乘上座標轉換：法線會跟著縮短，而有些載入器寫入烘焙模型的頂點時不會再把法線恢復成單位長度，
 *   模型因此變暗。
 *
 * @param matrices 要放大的座標轉換。
 * @param scale 縮放倍率。
 */
internal fun scaleLikeEntityPreview(matrices: PoseStack, scale: Float) {
    matrices.scale(scale, scale, -scale)
}
