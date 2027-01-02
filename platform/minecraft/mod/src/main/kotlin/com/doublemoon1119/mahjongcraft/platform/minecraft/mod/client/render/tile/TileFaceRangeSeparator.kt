package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.UnlitImageRenderType
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.FULL_BRIGHT_LIGHT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setLight
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setUv
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.mojang.blaze3d.vertex.PoseStack
import kotlin.math.roundToInt

/**
 * 牌面範圍中間的波浪圖，畫在第一張與最後一張牌面之間的正中央。
 *
 * 使用專用小圖而不是文字的「~」，位置與字型、資源包的字型替換無關。圖為白色，世界面板可依文字顏色著色。
 */
object TileFaceRangeSeparator {
    /** 波浪圖的貼圖。 */
    private val TEXTURE: Identifier = resourceId("mahjongcraft", "textures/gui/tile_range_separator.png")

    /** 貼圖寬度，以像素計，也是世界面板上一倍大小時佔用的寬度。 */
    const val WIDTH: Int = 7

    /** 貼圖高度，以像素計。 */
    const val HEIGHT: Int = 3

    /**
     * 在 GUI 指定範圍的正中央畫波浪圖。
     *
     * @param context GUI 繪製上下文。
     * @param x 範圍左上角 X 座標。
     * @param y 範圍左上角 Y 座標。
     * @param width 範圍寬度。
     * @param height 範圍高度。
     * @param scale 放大倍數。
     */
    fun renderGui(context: GuiCanvas, x: Int, y: Int, width: Int, height: Int, scale: Int) {
        val drawWidth = WIDTH * scale
        val drawHeight = HEIGHT * scale
        context.blit(TEXTURE, x + (width - drawWidth) / 2, y + (height - drawHeight) / 2, drawWidth, drawHeight, 0f, 0f, WIDTH, HEIGHT, WIDTH, HEIGHT, translucent = true)
    }

    /**
     * 在世界面板的局部座標畫一倍大小的波浪圖，垂直中心在 [centerY]。
     *
     * @param left 左緣。
     * @param centerY 垂直中心。
     * @param colorRgb 著色的 RGB 顏色。
     * @param alpha 顯示透明度，會限制在 0 到 1。
     * @param z 局部深度。
     * @param matrices 目前的模型矩陣。
     * @param canvas 繪製環境。
     */
    fun renderWorldPanel(left: Float, centerY: Float, colorRgb: Int, alpha: Float, z: Float, matrices: PoseStack, canvas: WorldCanvas) {
        canvas.geometry(matrices, UnlitImageRenderType.get(TEXTURE)) { pose, buffer ->
            val matrix = pose.pose()
            val top = centerY - HEIGHT / 2f
            val red = colorRgb shr 16 and 0xFF
            val green = colorRgb shr 8 and 0xFF
            val blue = colorRgb and 0xFF
            val opacity = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
            fun vertex(x: Float, y: Float, u: Float, v: Float) {
                buffer.addVertex(matrix, x, y, z).setColor(red, green, blue, opacity).setUv(u, v).setLight(FULL_BRIGHT_LIGHT).finishVertex()
            }
            vertex(left, top, 0f, 0f)
            vertex(left + WIDTH, top, 1f, 0f)
            vertex(left + WIDTH, top + HEIGHT, 1f, 1f)
            vertex(left, top + HEIGHT, 0f, 1f)
        }
    }
}
