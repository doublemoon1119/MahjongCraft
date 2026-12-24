package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongScoringStickEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickDenomination
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.item.ItemDisplayContext

/** 畫出一支點棒，不需要實體，也不需要在世界中。 */
object MahjongScoringStickModel {
    /**
     * 補償點棒模型 Y 軸幾何中心偏離標準方塊中心（16 單位模型空間的 Y=8）的位移。
     * 單位已換算成最終世界座標，可以直接在呼叫物品繪製器之前 `translate`。
     *
     * - `mahjong_scoring_stick_base.json` 的 `body` 元素 Y 範圍是 `[0, 0.5]`，中心在 `0.25`。
     *   牌的元素 Y 範圍是 `[0, 16]`，中心正好是 8。
     * - 原始補償量是 `(8 - 0.25) / 16` 個模型單位。
     * - 點棒的縮放（`0.4`）烘焙在 `mahjong_scoring_stick_base.json` 的 `head` display 區塊，只在物品繪製器內部套用。
     *   這段補償寫在呼叫物品繪製器**之前**，也就是縮放套用之前，因此必須自行乘上同一個 `0.4`。
     * - 骰子 [MahjongDiceModel] 的 `MODEL_CENTER_OFFSET_Y` 不需要乘縮放：
     *   骰子的縮放是自己呼叫 `matrices.scale(...)`，補償寫在 scale 之後，兩者都在物品繪製器之外。
     */
    private const val MODEL_Y_CENTER_COMPENSATION: Double = (8.0 - 0.25) / 16.0 * 0.4

    /**
     * 畫出一支點棒。
     *
     * @param denomination 面額。
     * @param yaw 水平朝向。
     * @param matrices 目前模型矩陣，原點在點棒底面中心。
     * @param vertexConsumers 頂點緩衝。
     * @param light 光照。
     */
    fun render(
        denomination: MahjongScoringStickDenomination,
        yaw: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        matrices.pushPose()
        matrices.translate(0.0, MahjongScoringStickEntity.STICK_HEIGHT / 2.0, 0.0)
        matrices.mulPose(Axis.YP.rotationDegrees(-yaw + 180.0f))
        matrices.translate(0.0, MODEL_Y_CENTER_COMPENSATION, 0.0)
        val stack = MahjongScoringStickStacks.of(denomination)
        Minecraft.getInstance().itemRenderer.renderStatic(stack, ItemDisplayContext.HEAD, light, OverlayTexture.NO_OVERLAY, matrices, vertexConsumers, null, 0)
        matrices.popPose()
    }
}
