package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.network.chat.Component

/**
 * 結算排行面板右下角教玩家查看明細的提示。滑鼠模式中是點擊玩家，平常是蹲下看著玩家。
 *
 * - 兩位以上玩家有收付明細時才有提示，見 [isOffered]。只有一位時明細一直顯示著，沒有別人可以查看。
 * - 有提示的面板底部固定多留一段放提示，看不看得到提示都不改變面板大小。
 * - 提示與面板右緣、下緣，以及與上方內容之間都至少留 [PADDING]。
 * - 玩家看著面板但還沒查看時才顯示，蹲下或點了玩家後消失。
 */
internal object SettlementInspectHint {
    /** 提示與面板右緣、下緣及上方內容之間的距離。 */
    const val PADDING: Float = 8f

    /** 提示文字的縮放，比面板其他文字小。 */
    private const val SCALE: Float = 0.75f

    /** 提示文字的顏色，淡灰色。 */
    private const val RGB: Int = 0xA0A0A0

    /** 提示文字相對面板文字的不透明度，看得到但不搶眼。 */
    private const val OPACITY: Float = 0.7f

    /**
     * 這個面板有沒有提示。
     *
     * @param lineCounts 每位玩家的收付明細行數。
     * @return 兩位以上玩家有明細時為 true。
     */
    fun isOffered(lineCounts: List<Int>): Boolean = lineCounts.count { it > 0 } > 1

    /**
     * 放提示要在面板底部多留的高度：提示上方的間距加上提示文字。提示下方的間距沿用面板原本的底部留白。
     *
     * @return 多留的高度，以面板文字座標計。
     */
    fun bandHeight(): Float = PADDING + WorldPanelRenderer.VISIBLE_TEXT_HEIGHT * SCALE

    /**
     * 在面板右下角繪製提示。
     *
     * @param font 字型。
     * @param panelHalfWidth 面板半寬。
     * @param panelBottom 面板下界。
     * @param alpha 面板文字的不透明度。
     * @param matrices 目前的模型矩陣，原點在面板原點。
     * @param consumers 文字頂點緩衝。
     */
    fun render(font: Font, panelHalfWidth: Float, panelBottom: Float, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        if (alpha <= 0f) return
        val text = Component.translatable(
            if (MouseModeHook.cursorDirection() == null) MinecraftMessageKeys.SETTLEMENT_INSPECT_HINT else MinecraftMessageKeys.SETTLEMENT_CLICK_HINT,
        )
        matrices.pushPose()
        matrices.translate(panelHalfWidth - PADDING, panelBottom - PADDING - WorldPanelRenderer.VISIBLE_TEXT_HEIGHT * SCALE, 0f)
        matrices.scale(SCALE, SCALE, 1f)
        font.drawInBatch(
            text,
            // 字寬含最後一個字右側的 1 格字距，扣掉後文字右緣才真的離面板右緣 PADDING。
            1f - font.width(text),
            0f,
            WorldPanelRenderer.withAlpha(RGB, alpha * OPACITY),
            false,
            matrices.last().pose(),
            consumers,
            Font.DisplayMode.NORMAL,
            0,
            LightTexture.FULL_BRIGHT,
        )
        matrices.popPose()
    }
}
