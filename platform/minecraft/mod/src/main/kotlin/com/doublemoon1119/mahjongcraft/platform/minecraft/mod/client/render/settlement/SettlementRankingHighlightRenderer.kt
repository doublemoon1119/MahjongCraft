package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderType
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownIndicator
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import kotlin.math.roundToInt

/** 流局與胡牌結算共用的排名落定列高亮：底色、橫向掃光，以及名次數字由金色轉白的混色。 */
internal object SettlementRankingHighlightRenderer {
    /** 掃光的半寬。 */
    private const val SWEEP_HALF_WIDTH = 18f

    /** 目前顯示明細的那一行底色的最大透明度。 */
    private const val FOCUS_ALPHA = 0.22f

    /** 分隔線的顏色：與深色面板底色相襯的淺灰。 */
    private const val DIVIDER_RGB = 0xC8C8C8

    /** 分隔線的透明度，半透明地透出面板底色。 */
    private const val DIVIDER_ALPHA = 0.3f

    /** 分隔線從中間展開到全長的時間。 */
    private const val DIVIDER_REVEAL_TICKS = 8.0

    /** 指示器圓點的直徑，也是進度條的高度。 */
    private const val INDICATOR_DOT_SIZE = 3f

    /** 指示器進度條的長度。 */
    private const val INDICATOR_BAR_WIDTH = 12f

    /** 指示器各點之間的間距。 */
    private const val INDICATOR_GAP = 3f

    /** 指示器削去的角相對高度的比例。 */
    private const val INDICATOR_CORNER_RATIO = 0.25f

    /** 指示器沒輪到的點與進度條底色的顏色。 */
    private const val INDICATOR_IDLE_RGB = 0xFFFFFF

    /** 指示器沒輪到的點的透明度。 */
    private const val INDICATOR_IDLE_ALPHA = 0.45f

    /** 指示器進度條底色的透明度。 */
    private const val INDICATOR_TRACK_ALPHA = 0.25f

    /** 指示器進度條填滿部分的顏色，與排名標題的金色相同。 */
    private const val INDICATOR_FILL_RGB = 0xFFD45A

    /** 分隔線厚度的一半。 */
    private const val DIVIDER_HALF_THICKNESS = 1f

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
     */
    fun render(
        panelHalfWidth: Float,
        y: Float,
        alpha: Float,
        effect: SettlementRankingSettledEffect.State,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        if (!effect.active) return
        val left = -panelHalfWidth + 5f
        val right = panelHalfWidth - 5f
        val bottom = y + 11f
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
     * 標示明細區目前顯示的那一行：淡淡的金色底色。
     *
     * @param panelHalfWidth 排名面板半寬。
     * @param y 排名列頂部 Y 座標。
     * @param alpha 底色透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供底色頂點緩衝。
     */
    fun renderFocus(panelHalfWidth: Float, y: Float, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        renderQuad(-panelHalfWidth + 5f, panelHalfWidth - 5f, y - 3f, y + 11f, alpha * FOCUS_ALPHA, matrices, consumers)
    }

    /**
     * 排名列與明細區之間的分隔線：半透明的淺灰色。出現時從中間往左右展開並淡入。
     *
     * @param panelHalfWidth 排名面板半寬。
     * @param y 分隔線的 Y 座標。
     * @param alpha 面板透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供分隔線頂點緩衝。
     * @param progress 出現的進度，0 為還沒出現、1 為完全展開，見 [dividerProgress]。
     */
    fun renderDivider(panelHalfWidth: Float, y: Float, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource, progress: Float = 1f) {
        if (progress <= 0f) return
        val eased = 1f - (1f - progress.coerceIn(0f, 1f)).let { it * it }
        val halfLength = (panelHalfWidth - 8f) * eased
        val left = -halfLength
        val right = halfLength
        val top = y - DIVIDER_HALF_THICKNESS
        val bottom = y + DIVIDER_HALF_THICKNESS
        renderSolid(left, right, top, bottom, DIVIDER_RGB, alpha * eased * DIVIDER_ALPHA, matrices, consumers)
    }

    /**
     * 明細區輪流顯示的指示器：有明細的玩家各一個小圓點，目前這位的點拉長成進度條，靠右對齊。
     *
     * @param indicator 指示器的狀態。
     * @param rightX 指示器的右界。
     * @param textTop 同一行文字的上緣，指示器與文字上下置中。
     * @param alpha 透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供指示器頂點緩衝。
     */
    fun renderIndicator(indicator: SettlementBreakdownIndicator, rightX: Float, textTop: Float, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        val top = WorldPanelRenderer.iconTopCenteredOnText(textTop, INDICATOR_DOT_SIZE)
        val bottom = top + INDICATOR_DOT_SIZE
        var left = rightX - (indicator.count - 1) * (INDICATOR_DOT_SIZE + INDICATOR_GAP) - INDICATOR_BAR_WIDTH
        repeat(indicator.count) { index ->
            if (index == indicator.current) {
                val right = left + INDICATOR_BAR_WIDTH
                renderRounded(left, right, top, bottom, INDICATOR_IDLE_RGB, alpha * INDICATOR_TRACK_ALPHA, matrices, consumers)
                renderRounded(left, left + INDICATOR_BAR_WIDTH * indicator.progress, top, bottom, INDICATOR_FILL_RGB, alpha, matrices, consumers)
                left = right + INDICATOR_GAP
            } else {
                renderRounded(left, left + INDICATOR_DOT_SIZE, top, bottom, INDICATOR_IDLE_RGB, alpha * INDICATOR_IDLE_ALPHA, matrices, consumers)
                left += INDICATOR_DOT_SIZE + INDICATOR_GAP
            }
        }
    }

    /**
     * 分隔線出現的進度：最後一行排名滑進來之後才開始展開。
     *
     * @param elapsed 面板時間軸上目前的 tick。
     * @param lastRowRevealedTick 同一時間軸上最後一行排名完全出現的 tick。
     * @return 0 到 1 的進度。
     */
    fun dividerProgress(elapsed: Double, lastRowRevealedTick: Double): Float = ((elapsed - lastRowRevealedTick) / DIVIDER_REVEAL_TICKS).coerceIn(0.0, 1.0).toFloat()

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
     * 以單一顏色繪製四角削去的矩形，小尺寸時看起來接近圓點或圓角長條。三塊矩形互不重疊，半透明時顏色一致。
     *
     * @param left 左緣。
     * @param right 右緣。
     * @param top 上緣。
     * @param bottom 下緣。
     * @param rgb 顏色。
     * @param alpha 透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供頂點緩衝。
     */
    private fun renderRounded(
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        rgb: Int,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val inset = minOf((bottom - top) * INDICATOR_CORNER_RATIO, (right - left) / 2f)
        renderSolid(left, right, top + inset, bottom - inset, rgb, alpha, matrices, consumers)
        renderSolid(left + inset, right - inset, top, top + inset, rgb, alpha, matrices, consumers)
        renderSolid(left + inset, right - inset, bottom - inset, bottom, rgb, alpha, matrices, consumers)
    }

    /**
     * 以單一顏色繪製半透明矩形。
     *
     * @param left 左緣。
     * @param right 右緣。
     * @param top 上緣。
     * @param bottom 下緣。
     * @param rgb 顏色。
     * @param alpha 透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供頂點緩衝。
     */
    private fun renderSolid(
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        rgb: Int,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val a = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
        if (right <= left || bottom <= top || a <= 0) return
        val red = (rgb shr 16) and 0xFF
        val green = (rgb shr 8) and 0xFF
        val blue = rgb and 0xFF
        val matrix = matrices.last().pose()
        val buffer = consumers.getBuffer(WorldPanelRenderType.layer)
        buffer.addVertex(matrix, left, top, HIGHLIGHT_Z).setColor(red, green, blue, a).finishVertex()
        buffer.addVertex(matrix, right, top, HIGHLIGHT_Z).setColor(red, green, blue, a).finishVertex()
        buffer.addVertex(matrix, right, bottom, HIGHLIGHT_Z).setColor(red, green, blue, a).finishVertex()
        buffer.addVertex(matrix, left, bottom, HIGHLIGHT_Z).setColor(red, green, blue, a).finishVertex()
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
