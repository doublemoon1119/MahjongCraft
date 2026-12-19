package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderType
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import kotlin.math.roundToInt

/** 流局與胡牌結算共用的排名落定列高亮：底色、橫向掃光，以及名次數字由金色轉白的混色。 */
internal object SettlementRankingHighlightRenderer {
    /** 掃光的半寬。 */
    private const val SWEEP_HALF_WIDTH = 18f

    /** 高亮 quad 的 Z 座標，位於面板底色之上、文字之下。 */
    private const val HIGHLIGHT_Z = 0.25f

    /**
     * 繪製排名落定列的底色高亮與橫向掃光。效果不活動時不繪製。
     *
     * @param panelHalfWidth 排名面板半寬。
     * @param y 排名列頂部 Y 座標。
     * @param alpha 排名列透明度。
     * @param effect 落定效果的透明度與掃光進度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供高亮頂點緩衝。
     * @param extraHeight 排名列在第一行文字之下多出的高度，例如另起一行的收付原因。
     */
    fun render(
        panelHalfWidth: Float,
        y: Float,
        alpha: Float,
        effect: SettlementRankingSettledEffect.State,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        extraHeight: Float = 0f,
    ) {
        if (!effect.active) return
        val left = -panelHalfWidth + 5f
        val right = panelHalfWidth - 5f
        val bottom = y + 11f + extraHeight
        renderQuad(left, right, y - 3f, bottom, alpha * effect.highlightAlpha, matrices, consumers)
        val sweepCenter = left + (right - left) * effect.sweepProgress
        renderQuad(
            left = maxOf(left, sweepCenter - SWEEP_HALF_WIDTH),
            right = minOf(right, sweepCenter + SWEEP_HALF_WIDTH),
            top = y - 3f,
            bottom = bottom,
            alpha = alpha * effect.highlightAlpha * 1.6f,
            matrices = matrices,
            consumers = consumers,
        )
    }

    /**
     * 逐通道混合兩個 RGB 顏色。
     *
     * @param from 混合起點 RGB 顏色。
     * @param to 混合終點 RGB 顏色。
     * @param progress 由起點往終點的混合進度，會限制在 0 到 1。
     * @return 混合後的 RGB 顏色。
     */
    fun mixRgb(from: Int, to: Int, progress: Float): Int {
        val amount = progress.coerceIn(0f, 1f)

        /**
         * 混合 RGB 顏色中指定位移的單一色彩頻道。
         *
         * @param shift 色彩頻道的位元位移。
         * @return 混合後的頻道值。
         */
        fun channel(shift: Int): Int = (((from shr shift) and 0xFF) + ((((to shr shift) and 0xFF) - ((from shr shift) and 0xFF)) * amount)).roundToInt()
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /**
     * 以金色漸層繪製單一半透明矩形高亮。
     *
     * @param left 矩形左緣。
     * @param right 矩形右緣。
     * @param top 矩形上緣。
     * @param bottom 矩形下緣。
     * @param alpha 矩形透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供高亮頂點緩衝。
     */
    private fun renderQuad(
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        if (right <= left || alpha <= 0f) return
        val matrix = matrices.last().pose()
        val buffer = consumers.getBuffer(WorldPanelRenderType.layer)
        val a = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        buffer.addVertex(matrix, left, top, HIGHLIGHT_Z).setColor(255, 205, 92, a).finishVertex()
        buffer.addVertex(matrix, right, top, HIGHLIGHT_Z).setColor(255, 238, 178, a).finishVertex()
        buffer.addVertex(matrix, right, bottom, HIGHLIGHT_Z).setColor(255, 238, 178, a).finishVertex()
        buffer.addVertex(matrix, left, bottom, HIGHLIGHT_Z).setColor(255, 205, 92, a).finishVertex()
    }
}
