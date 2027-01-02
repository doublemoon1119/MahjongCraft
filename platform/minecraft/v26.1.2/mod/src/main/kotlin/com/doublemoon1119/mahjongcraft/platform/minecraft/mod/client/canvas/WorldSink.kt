package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.util.FormattedCharSequence

/** [WorldCanvas] 的內容實際送到哪裡。世界、畫面中的場景與平面介面各有一種。 */
internal interface WorldSink {
    /**
     * 送出自訂圖形。
     *
     * @param matrices 目前的座標轉換。
     * @param layer 繪製方式。
     * @param draw 寫入頂點。不一定在返回之前執行。
     */
    fun geometry(matrices: PoseStack, layer: WorldLayer, draw: (PoseStack.Pose, VertexConsumer) -> Unit)

    /**
     * 送出一行沒有陰影的文字。
     *
     * @param matrices 目前的座標轉換。
     * @param line 文字與位置、顏色。
     */
    fun text(matrices: PoseStack, line: WorldText)

    /**
     * 送出以原版方式繪製的內容，例如物品、方塊與實體。
     *
     * @param submit 把內容交給原版的收集器。在返回之前執行。
     */
    fun vanilla(submit: (SubmitNodeCollector) -> Unit)
}

/**
 * 一行要畫的文字。
 *
 * @property text 文字。
 * @property x 左側位置。
 * @property y 上側位置。
 * @property color 文字的 ARGB 顏色。
 * @property outlineColor 外框的 ARGB 顏色，0 表示沒有外框。
 * @property light 光照值。
 */
internal class WorldText(
    val text: FormattedCharSequence,
    val x: Float,
    val y: Float,
    val color: Int,
    val outlineColor: Int,
    val light: Int,
)
