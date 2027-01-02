package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.BackgroundSlicer
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.embedded
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setUv
import com.mojang.blaze3d.vertex.PoseStack
import kotlin.math.roundToInt

/** 以一般狀態的底圖代替其他狀態時，疊在底圖上的淡白色。 */
private const val SUBSTITUTED_HIGHLIGHT_ALPHA = 0x20

/**
 * 畫出介面背景：資源包有提供底圖時畫底圖，否則填滿 [color]。
 *
 * @param background 要繪製的背景。
 * @param left 左界。
 * @param top 上界。
 * @param right 右界（不含）。
 * @param bottom 下界（不含）。
 * @param color 沒有底圖時的 ARGB 顏色，已包含 [opacity]。
 * @param opacity 底圖的不透明度，0 到 1。
 */
internal fun GuiCanvas.fillBackground(
    background: InterfaceBackground,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
    color: Int,
    opacity: Float = 1f,
) {
    if (!drawBackgroundImage(background, left, top, right, bottom, opacity)) fill(left, top, right, bottom, color)
}

/**
 * 資源包有提供底圖時畫出底圖。
 *
 * @param background 要繪製的背景。
 * @param left 左界。
 * @param top 上界。
 * @param right 右界（不含）。
 * @param bottom 下界（不含）。
 * @param opacity 底圖的不透明度，0 到 1。
 * @param highlightsSubstitute 以一般狀態的底圖代替時是否疊上淡白色。
 * @return 有底圖時為 true。為 false 時沒有畫任何東西，呼叫端以自己的顏色繪製。
 */
internal fun GuiCanvas.drawBackgroundImage(
    background: InterfaceBackground,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
    opacity: Float = 1f,
    highlightsSubstitute: Boolean = true,
): Boolean {
    val selected = InterfaceBackgroundImages.select(background) ?: return false
    embedded { matrices, canvas ->
        selected.image.draw(
            left = left.toFloat(),
            top = top.toFloat(),
            right = right.toFloat(),
            bottom = bottom.toFloat(),
            z = 0f,
            opacity = opacity,
            writesDepth = true,
            matrices = matrices,
            canvas = canvas,
        )
    }
    if (selected.substituted && highlightsSubstitute) fill(left, top, right, bottom, ((SUBSTITUTED_HIGHLIGHT_ALPHA * opacity).roundToInt() shl 24) or 0xFFFFFF)
    return true
}

/**
 * 在目前的座標轉換下畫出底圖。
 *
 * @param left 左界。
 * @param top 上界。
 * @param right 右界。
 * @param bottom 下界。
 * @param z 深度。
 * @param opacity 不透明度，0 到 1。
 * @param writesDepth 是否寫入深度，見 [BackgroundRenderType.get]。
 * @param matrices 目前的座標轉換。
 * @param canvas 繪製環境。
 */
internal fun BackgroundImage.draw(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    z: Float,
    opacity: Float,
    writesDepth: Boolean,
    matrices: PoseStack,
    canvas: WorldCanvas,
) {
    val alpha = (opacity.coerceIn(0f, 1f) * 255).roundToInt()
    if (alpha == 0) return
    canvas.geometry(matrices, BackgroundRenderType.get(texture, alpha, writesDepth)) { pose, buffer ->
        val matrix = pose.pose()
        BackgroundSlicer.slice(scaling, right - left, bottom - top).forEach { (x, y) ->
            buffer.addVertex(matrix, left + x.start, top + y.end, z).setUv(x.textureStart, y.textureEnd).setBackgroundAlpha(alpha).finishVertex()
            buffer.addVertex(matrix, left + x.end, top + y.end, z).setUv(x.textureEnd, y.textureEnd).setBackgroundAlpha(alpha).finishVertex()
            buffer.addVertex(matrix, left + x.end, top + y.start, z).setUv(x.textureEnd, y.textureStart).setBackgroundAlpha(alpha).finishVertex()
            buffer.addVertex(matrix, left + x.start, top + y.start, z).setUv(x.textureStart, y.textureStart).setBackgroundAlpha(alpha).finishVertex()
        }
    }
}
