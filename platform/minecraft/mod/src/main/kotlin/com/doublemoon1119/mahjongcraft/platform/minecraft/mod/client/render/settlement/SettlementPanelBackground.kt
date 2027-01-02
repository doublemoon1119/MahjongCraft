package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.InterfaceBackgroundImages
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.util.Mth
import kotlin.math.roundToInt

/**
 * 結算面板最外層的背景。
 *
 * - 在牌桌上方時使用原本的半透明底色。
 * - 滑鼠模式中面板固定在畫面上，後面就是整桌的牌，改用幾乎不透明的底色與細框。兩者之間隨鏡頭平順變化。
 * - 資源包有提供底圖時只畫底圖。
 */
internal object SettlementPanelBackground {
    /**
     * 畫出面板的背景。
     *
     * @param left 面板左界。
     * @param top 面板頂端。
     * @param right 面板右界。
     * @param bottom 面板底端。
     * @param worldArgb 在牌桌上方時的 ARGB 底色。
     * @param alpha 面板淡入淡出的不透明度，0 到 1。
     * @param screenShare 面板固定在畫面上的程度，見 [SettlementPanelPlacement.screenShare]。
     * @param z 面板深度。
     * @param matrices 目前的座標轉換矩陣。
     * @param canvas 繪製環境。
     * @param outlined 固定在畫面上時是否加上細框。
     */
    fun draw(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        worldArgb: Int,
        alpha: Float,
        screenShare: Float,
        z: Float,
        matrices: PoseStack,
        canvas: WorldCanvas,
        outlined: Boolean = true,
    ) {
        val argb = argbAt(worldArgb, screenShare)
        WorldPanelRenderer.drawPanel(
            background = InterfaceBackground.SETTLEMENT,
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            color = WorldPanelRenderer.withAlpha(argb, (argb ushr 24) / 255f * alpha),
            z = z,
            matrices = matrices,
            canvas = canvas,
            opacity = alpha,
        )
        val outlineAlpha = alpha * screenShare
        if (!outlined || outlineAlpha <= 0f || InterfaceBackgroundImages.select(InterfaceBackground.SETTLEMENT) != null) return
        val outline = WorldPanelRenderer.withAlpha(OUTLINE_RGB, outlineAlpha)
        fun edge(x1: Float, y1: Float, x2: Float, y2: Float) = WorldPanelRenderer.drawBackground(x1, y1, x2, y2, outline, z, matrices, canvas)
        edge(left, top, right, top + OUTLINE_WIDTH)
        edge(left, bottom - OUTLINE_WIDTH, right, bottom)
        edge(left, top + OUTLINE_WIDTH, left + OUTLINE_WIDTH, bottom - OUTLINE_WIDTH)
        edge(right - OUTLINE_WIDTH, top + OUTLINE_WIDTH, right, bottom - OUTLINE_WIDTH)
    }

    /**
     * 面板從牌桌上方移到畫面上途中的底色。原本的底色不是黑色時保留色相，只提高不透明度。
     *
     * @param worldArgb 在牌桌上方時的 ARGB 底色。
     * @param screenShare 面板固定在畫面上的程度，0 到 1。
     * @return 這時的 ARGB 底色。
     */
    fun argbAt(worldArgb: Int, screenShare: Float): Int {
        val worldRgb = worldArgb and 0xFFFFFF
        val worldAlpha = worldArgb ushr 24
        val screenRgb = if (worldRgb == 0) SCREEN_RGB else worldRgb
        fun channel(from: Int, to: Int): Int = Mth.lerp(screenShare, from.toFloat(), to.toFloat()).roundToInt()
        fun rgbChannel(shift: Int): Int = channel(worldRgb shr shift and 0xFF, screenRgb shr shift and 0xFF) shl shift
        return (channel(worldAlpha, maxOf(worldAlpha, SCREEN_ALPHA)) shl 24) or rgbChannel(16) or rgbChannel(8) or rgbChannel(0)
    }

    /** 固定在畫面上時的底色，與滑鼠模式的深色按鈕相同。 */
    private const val SCREEN_RGB: Int = 0x101722

    /** 固定在畫面上時底色的不透明度，約 95%。 */
    private const val SCREEN_ALPHA: Int = 0xF2

    /** 細框的顏色，與滑鼠模式的深色按鈕相同。 */
    private const val OUTLINE_RGB: Int = 0x8A98A8

    /** 細框的寬度，以面板的文字座標表示。 */
    private const val OUTLINE_WIDTH: Float = 0.5f
}
