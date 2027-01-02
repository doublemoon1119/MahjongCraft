package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.math.Axis
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import org.joml.Vector3f
import kotlin.math.roundToInt

/**
 * 繪製畫面、元件與 HUD 的環境。
 *
 * - 原版的繪製環境在不同 Minecraft 版本有不同的型別與功能，共用的程式只使用這裡的方法。
 * - 座標是目前平移與縮放下的畫面座標，顏色是 ARGB。文字顏色沒有指定不透明度時視為不透明。
 * - 沒有「目前顏色」可以設定。要讓一段內容變淡時使用 [tinted]。
 *
 * @property graphics 這個版本的原版繪製環境，供同樣只屬於特定版本的程式使用。
 */
class GuiCanvas(val graphics: GuiGraphics) {
    /** 目前的著色。沒有時為 null。 */
    private var tint: Tint? = null

    /** 畫面寬度。 */
    fun guiWidth(): Int = graphics.guiWidth()

    /** 畫面高度。 */
    fun guiHeight(): Int = graphics.guiHeight()

    /** 送出累積的內容，之後改變圖片或裁切範圍不影響它們。 */
    fun flush() = graphics.flush()

    /** 保存目前的平移與縮放，以 [popPose] 還原。 */
    fun pushPose() = graphics.pose().pushPose()

    /** 還原最近一次 [pushPose] 保存的平移與縮放。 */
    fun popPose() = graphics.pose().popPose()

    /**
     * 平移之後的內容。
     *
     * @param x 水平距離。
     * @param y 垂直距離。
     */
    fun translate(x: Float, y: Float) = graphics.pose().translate(x, y, 0f)

    /**
     * 縮放之後的內容。
     *
     * @param x 水平倍率。
     * @param y 垂直倍率。
     */
    fun scale(x: Float, y: Float) = graphics.pose().scale(x, y, 1f)

    /**
     * 旋轉之後的內容。
     *
     * @param degrees 順時針的角度。
     */
    fun rotate(degrees: Float) = graphics.pose().mulPose(Axis.ZP.rotationDegrees(degrees))

    /**
     * 畫出疊在先前內容上方的一層。離開後不得再畫應該被這一層蓋住的內容。
     *
     * @param depth 往前的距離。數值較大的層在上方。
     * @param draw 畫出這一層。
     */
    fun layer(depth: Float, draw: () -> Unit) {
        graphics.pose().pushPose()
        try {
            graphics.pose().translate(0f, 0f, depth)
            draw()
        } finally {
            graphics.pose().popPose()
        }
    }

    /**
     * 以指定的著色畫出一段內容。巢狀使用時以內層的著色取代外層，離開後恢復外層。
     *
     * @param opacity 不透明度，0 到 1。
     * @param brightness 亮度，0 到 1。
     * @param draw 畫出內容。
     */
    fun tinted(opacity: Float, brightness: Float = 1f, draw: () -> Unit) {
        val outer = tint
        graphics.flush()
        tint = Tint(brightness = brightness, opacity = opacity)
        applyTint()
        try {
            draw()
        } finally {
            graphics.flush()
            tint = outer
            applyTint()
        }
    }

    /** 套用目前的著色。沒有著色時恢復原本的顏色。 */
    private fun applyTint() {
        val current = tint ?: Tint.NONE
        graphics.setColor(current.brightness, current.brightness, current.brightness, current.opacity)
        if (tint != null) RenderSystem.enableBlend()
    }

    /** 原版元件與物品會改變顏色。畫完之後送出它們的內容，讓後續內容沿用目前的著色。 */
    internal fun restoreTint() {
        if (tint == null) return
        graphics.flush()
        applyTint()
    }

    /**
     * 之後的內容只畫出範圍內的部分，以 [disableScissor] 結束。範圍以畫面座標指定，不受平移與縮放影響。
     *
     * @param left 左界。
     * @param top 上界。
     * @param right 右界（不含）。
     * @param bottom 下界（不含）。
     */
    fun enableScissor(left: Int, top: Int, right: Int, bottom: Int) = graphics.enableScissor(left, top, right, bottom)

    /**
     * 依目前的平移與縮放開始裁切，以 [disableScissor] 結束。
     *
     * @param left 左界。
     * @param top 上界。
     * @param right 右界（不含）。
     * @param bottom 下界（不含）。
     */
    fun enablePoseScissor(left: Int, top: Int, right: Int, bottom: Int) {
        val pose = graphics.pose().last().pose()
        val start = pose.transformPosition(left.toFloat(), top.toFloat(), 0f, Vector3f())
        val end = pose.transformPosition(right.toFloat(), bottom.toFloat(), 0f, Vector3f())
        graphics.enableScissor(start.x.roundToInt(), start.y.roundToInt(), end.x.roundToInt(), end.y.roundToInt())
    }

    /** 結束最近一次開始的裁切。 */
    fun disableScissor() = graphics.disableScissor()

    /**
     * 填滿一塊範圍。
     *
     * @param left 左界。
     * @param top 上界。
     * @param right 右界（不含）。
     * @param bottom 下界（不含）。
     * @param color 顏色。
     */
    fun fill(left: Int, top: Int, right: Int, bottom: Int, color: Int) = graphics.fill(left, top, right, bottom, color)

    /**
     * 畫出一像素寬的外框。
     *
     * @param x 左界。
     * @param y 上界。
     * @param width 寬度。
     * @param height 高度。
     * @param color 顏色。
     */
    fun renderOutline(x: Int, y: Int, width: Int, height: Int, color: Int) = graphics.renderOutline(x, y, width, height, color)

    /**
     * 畫出一行文字。
     *
     * @param font 字型。
     * @param text 文字。
     * @param x 左界。
     * @param y 上界。
     * @param color 顏色。
     * @param shadow 是否畫出陰影。
     */
    fun drawString(font: Font, text: String, x: Int, y: Int, color: Int, shadow: Boolean = true) {
        graphics.drawString(font, text, x, y, color, shadow)
    }

    /**
     * 畫出一行文字。
     *
     * @param font 字型。
     * @param text 文字。
     * @param x 左界。
     * @param y 上界。
     * @param color 顏色。
     * @param shadow 是否畫出陰影。
     */
    fun drawString(font: Font, text: Component, x: Int, y: Int, color: Int, shadow: Boolean = true) {
        graphics.drawString(font, text, x, y, color, shadow)
    }

    /**
     * 畫出一行文字。
     *
     * @param font 字型。
     * @param text 文字。
     * @param x 左界。
     * @param y 上界。
     * @param color 顏色。
     * @param shadow 是否畫出陰影。
     */
    fun drawString(font: Font, text: FormattedCharSequence, x: Int, y: Int, color: Int, shadow: Boolean = true) {
        graphics.drawString(font, text, x, y, color, shadow)
    }

    /**
     * 畫出水平置中的一行文字。
     *
     * @param font 字型。
     * @param text 文字。
     * @param centerX 水平中心。
     * @param y 上界。
     * @param color 顏色。
     */
    fun drawCenteredString(font: Font, text: String, centerX: Int, y: Int, color: Int) = graphics.drawCenteredString(font, text, centerX, y, color)

    /**
     * 畫出水平置中的一行文字。
     *
     * @param font 字型。
     * @param text 文字。
     * @param centerX 水平中心。
     * @param y 上界。
     * @param color 顏色。
     */
    fun drawCenteredString(font: Font, text: Component, centerX: Int, y: Int, color: Int) = graphics.drawCenteredString(font, text, centerX, y, color)

    /**
     * 畫出水平置中的一行文字。
     *
     * @param font 字型。
     * @param text 文字。
     * @param centerX 水平中心。
     * @param y 上界。
     * @param color 顏色。
     */
    fun drawCenteredString(font: Font, text: FormattedCharSequence, centerX: Int, y: Int, color: Int) = graphics.drawCenteredString(font, text, centerX, y, color)

    /**
     * 以原本的大小畫出圖片的一部分，圖片大小為 256 x 256。
     *
     * @param texture 圖片。
     * @param x 左界。
     * @param y 上界。
     * @param u 圖片中的左界。
     * @param v 圖片中的上界。
     * @param width 寬度。
     * @param height 高度。
     */
    fun blit(texture: ResourceLocation, x: Int, y: Int, u: Int, v: Int, width: Int, height: Int) = graphics.blit(texture, x, y, u, v, width, height)

    /**
     * 畫出縮放後的圖片的一部分。
     *
     * @param texture 圖片。
     * @param x 左界。
     * @param y 上界。
     * @param width 寬度。
     * @param height 高度。
     * @param u 圖片中的左界。
     * @param v 圖片中的上界。
     * @param regionWidth 圖片中的寬度。
     * @param regionHeight 圖片中的高度。
     * @param textureWidth 圖片的寬度。
     * @param textureHeight 圖片的高度。
     * @param translucent 圖片是否有半透明的部分。
     */
    fun blit(
        texture: ResourceLocation,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        u: Float,
        v: Float,
        regionWidth: Int,
        regionHeight: Int,
        textureWidth: Int,
        textureHeight: Int,
        translucent: Boolean = false,
    ) {
        if (translucent) {
            RenderSystem.enableBlend()
            RenderSystem.defaultBlendFunc()
        }
        graphics.blit(texture, x, y, width, height, u, v, regionWidth, regionHeight, textureWidth, textureHeight)
        if (translucent && tint == null) RenderSystem.disableBlend()
    }

    /**
     * 畫出物品圖示，邊長 16 像素。
     *
     * @param stack 物品。
     * @param x 左界。
     * @param y 上界。
     */
    fun renderItem(stack: ItemStack, x: Int, y: Int) {
        graphics.renderItem(stack, x, y)
        restoreTint()
    }

    /**
     * 畫出物品圖示上的數量與耐久度。
     *
     * @param font 字型。
     * @param stack 物品。
     * @param x 圖示的左界。
     * @param y 圖示的上界。
     */
    fun renderItemDecorations(font: Font, stack: ItemStack, x: Int, y: Int) = graphics.renderItemDecorations(font, stack, x, y)

    /**
     * 畫出游標停在物品欄格子上的亮色，邊長 16 像素。
     *
     * @param x 左界。
     * @param y 上界。
     */
    fun renderSlotHighlight(x: Int, y: Int) = AbstractContainerScreen.renderSlotHighlight(graphics, x, y, 0)

    /**
     * 畫出單行提示框。
     *
     * @param font 字型。
     * @param text 提示文字。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     */
    fun renderTooltip(font: Font, text: Component, mouseX: Int, mouseY: Int) = graphics.renderTooltip(font, text, mouseX, mouseY)

    /**
     * 畫出已經換行的提示框。
     *
     * @param font 字型。
     * @param lines 各行文字。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     */
    fun renderTooltip(font: Font, lines: List<FormattedCharSequence>, mouseX: Int, mouseY: Int) = graphics.renderTooltip(font, lines, mouseX, mouseY)

    /**
     * 在指定的位置畫出已經換行的提示框。
     *
     * @param font 字型。
     * @param lines 各行文字。
     * @param positioner 決定位置的方式。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     */
    fun renderTooltip(font: Font, lines: List<FormattedCharSequence>, positioner: ClientTooltipPositioner, mouseX: Int, mouseY: Int) = graphics.renderTooltip(font, lines, positioner, mouseX, mouseY)

    /**
     * 畫出多行提示框，每個元素一行。
     *
     * @param font 字型。
     * @param lines 各行文字。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     */
    fun renderComponentTooltip(font: Font, lines: List<Component>, mouseX: Int, mouseY: Int) = graphics.renderComponentTooltip(font, lines, mouseX, mouseY)

    /**
     * 畫出提示框的底，文字由呼叫端另外畫。
     *
     * @param x 文字範圍的左界。
     * @param y 文字範圍的上界。
     * @param width 文字範圍的寬度。
     * @param height 文字範圍的高度。
     */
    fun renderTooltipBackground(x: Int, y: Int, width: Int, height: Int) = TooltipRenderUtil.renderTooltipBackground(graphics, x, y, width, height, 0)

    /**
     * 一段內容的著色。
     *
     * @property brightness 亮度。
     * @property opacity 不透明度。
     */
    private data class Tint(val brightness: Float, val opacity: Float) {
        companion object {
            /** 不改變顏色。 */
            val NONE = Tint(brightness = 1f, opacity = 1f)
        }
    }
}
