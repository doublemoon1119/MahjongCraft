package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.vertex.PoseStack

/**
 * 依原版物品欄的方式放大座標：三軸放大 [scale] 倍並翻轉 Z 軸。法線維持單位長度。
 *
 * @param matrices 要放大的座標轉換。
 * @param scale 縮放倍率。
 */
internal fun scaleLikeEntityPreview(matrices: PoseStack, scale: Float) {
    matrices.scale(scale, scale, -scale)
}
