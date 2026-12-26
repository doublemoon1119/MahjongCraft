package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.InterfaceBackgroundImages
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.draw
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

/** 常駐世界面板共用的單一深色背景、動態測量與文字繪製 helper。 */
object WorldPanelRenderer {
    /**
     * 在目前矩陣下繪製指定顏色的矩形背景。
     *
     * @param left 矩形左界。
     * @param top 矩形頂端。
     * @param right 矩形右界。
     * @param bottom 矩形底端。
     * @param color ARGB 背景顏色。
     * @param z 矩形深度。
     * @param matrices 目前的座標轉換矩陣。
     * @param consumers 接收矩形頂點的繪製緩衝來源。
     */
    fun drawBackground(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        color: Int,
        z: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val matrix = matrices.last().pose()
        val buffer = consumers.getBuffer(WorldPanelRenderType.layer)
        val alpha = color ushr 24 and 0xFF
        val red = color ushr 16 and 0xFF
        val green = color ushr 8 and 0xFF
        val blue = color and 0xFF
        buffer.addVertex(matrix, left, top, z).setColor(red, green, blue, alpha).finishVertex()
        buffer.addVertex(matrix, right, top, z).setColor(red, green, blue, alpha).finishVertex()
        buffer.addVertex(matrix, right, bottom, z).setColor(red, green, blue, alpha).finishVertex()
        buffer.addVertex(matrix, left, bottom, z).setColor(red, green, blue, alpha).finishVertex()
    }

    /**
     * 畫出面板的背景：資源包有提供底圖時畫底圖，否則填滿 [color]。
     *
     * @param background 要繪製的背景。
     * @param left 面板左界。
     * @param top 面板頂端。
     * @param right 面板右界。
     * @param bottom 面板底端。
     * @param color 沒有底圖時的 ARGB 顏色，已包含 [opacity]。
     * @param z 面板深度。
     * @param matrices 目前的座標轉換矩陣。
     * @param consumers 接收面板頂點的繪製緩衝來源。
     * @param opacity 面板淡入淡出的不透明度，0 到 1。只用於底圖。
     */
    internal fun drawPanel(
        background: InterfaceBackground,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        color: Int,
        z: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        opacity: Float = 1f,
    ) {
        val selected = InterfaceBackgroundImages.select(background)
        if (selected == null) {
            drawBackground(left, top, right, bottom, color, z, matrices, consumers)
        } else {
            selected.image.draw(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                z = z,
                opacity = opacity,
                writesDepth = false,
                matrices = matrices,
                consumers = consumers,
            )
        }
    }

    /**
     * 在指定深度繪製不帶陰影的文字，完成後還原矩陣堆疊。
     *
     * 面板的背景不受世界的光照影響，文字也一律以原本的顏色顯示，在晚上或暗處才不會變得與背景相近。
     *
     * @param renderer 文字繪製器。
     * @param text 要繪製的文字。
     * @param x 文字左界。
     * @param y 文字頂端。
     * @param color 文字顏色。
     * @param z 相對目前矩陣的深度偏移。
     * @param matrices 目前的座標轉換矩陣。
     * @param consumers 接收文字頂點的繪製緩衝來源。
     */
    fun drawText(
        renderer: Font,
        text: Component,
        x: Float,
        y: Float,
        color: Int,
        z: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        matrices.pushPose()
        matrices.translate(0.0, 0.0, z.toDouble())
        renderer.drawInBatch(text, x, y, color, false, matrices.last().pose(), consumers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT)
        matrices.popPose()
    }

    /**
     * 雙面面板在目前的座標轉換下，觀看者是否在正面那一側。不是時只畫轉了半圈的背面。
     *
     * @param matrices 面板正面的座標轉換。
     * @return 在正面那一側時為 true。
     */
    fun facesViewer(matrices: PoseStack): Boolean = PanelFacing.facesViewer(matrices.last().pose(), RenderSystem.getProjectionMatrix())

    /**
     * 不帶陰影的文字看得見的字高：英數字從頂端到基線，不含下伸部分。圖示與同列文字以這段高度互相置中。
     */
    const val VISIBLE_TEXT_HEIGHT: Float = 7f

    /**
     * 讓文字看得見的部分以 [centerY] 為中線時，文字頂端的位置。
     *
     * @param centerY 要對齊的中線，例如旁邊頭像的中心。
     * @param scale 文字的縮放倍數。
     * @return 文字頂端。
     */
    fun textTopCenteredOn(centerY: Float, scale: Float = 1f): Float = centerY - VISIBLE_TEXT_HEIGHT * scale / 2f

    /**
     * 讓圖示與同列文字看得見的部分中線一致時，圖示頂端的位置。
     *
     * @param textTop 文字頂端。
     * @param iconHeight 圖示高度。
     * @param scale 文字的縮放倍數。
     * @return 圖示頂端。
     */
    fun iconTopCenteredOnText(textTop: Float, iconHeight: Float, scale: Float = 1f): Float = textTop + VISIBLE_TEXT_HEIGHT * scale / 2f - iconHeight / 2f

    /**
     * 依實際字型像素寬度截斷並補 `...`。寬度連省略號都容納不了時仍保留省略號。
     *
     * @param renderer 測量文字寬度的繪製器。
     * @param value 原始文字。
     * @param maxWidth 可用的像素寬度。
     * @return 原文或截斷後附省略號的文字。
     */
    fun fitText(renderer: Font, value: String, maxWidth: Int): String {
        if (renderer.width(value) <= maxWidth) return value
        val suffix = "..."
        return renderer.plainSubstrByWidth(value, (maxWidth - renderer.width(suffix)).coerceAtLeast(0)) + suffix
    }

    /**
     * 將 RGB 顏色與指定透明度組成 ARGB 顏色，取代輸入原有的透明度。
     *
     * @param rgb 使用低 24 位元的 RGB 顏色。
     * @param alpha 透明度。限制在 0 到 1 後換算成 8 位元。
     * @return 組合後的 ARGB 顏色。
     */
    fun withAlpha(rgb: Int, alpha: Float): Int = ((alpha.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or (rgb and 0xFFFFFF)

    /**
     * 計算淡入、持續顯示與淡出三階段的透明度。區間外完全透明。
     *
     * @param value 目前進度。
     * @param inStart 淡入起點。
     * @param inEnd 淡入終點。呼叫端須確保各端點依序排列。
     * @param outStart 淡出起點。
     * @param outEnd 淡出終點，抵達時完全透明。
     * @return 各階段線性插值的透明度。
     */
    fun phaseAlpha(value: Double, inStart: Double, inEnd: Double, outStart: Double, outEnd: Double): Float = when {
        value < inStart || value >= outEnd -> 0f
        value < inEnd -> ((value - inStart) / (inEnd - inStart)).toFloat()
        value > outStart -> ((outEnd - value) / (outEnd - outStart)).toFloat()
        else -> 1f
    }
}
