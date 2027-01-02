package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import org.joml.Matrix3x2f
import org.joml.Vector2f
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
class GuiCanvas(val graphics: GuiGraphicsExtractor) {
    /** 目前的著色。沒有時為 null。 */
    private var tint: Tint? = null

    /** 畫面寬度。 */
    fun guiWidth(): Int = graphics.guiWidth()

    /** 畫面高度。 */
    fun guiHeight(): Int = graphics.guiHeight()

    /** 送出累積的內容，之後改變圖片或裁切範圍不影響它們。這個版本的每項內容各自記下圖片與裁切範圍，不需要送出。 */
    fun flush() = Unit

    /** 保存目前的平移與縮放，以 [popPose] 還原。 */
    fun pushPose() {
        graphics.pose().pushMatrix()
    }

    /** 還原最近一次 [pushPose] 保存的平移與縮放。 */
    fun popPose() {
        graphics.pose().popMatrix()
    }

    /**
     * 平移之後的內容。
     *
     * @param x 水平距離。
     * @param y 垂直距離。
     */
    fun translate(x: Float, y: Float) {
        graphics.pose().translate(x, y)
    }

    /**
     * 縮放之後的內容。
     *
     * @param x 水平倍率。
     * @param y 垂直倍率。
     */
    fun scale(x: Float, y: Float) {
        graphics.pose().scale(x, y)
    }

    /**
     * 旋轉之後的內容。
     *
     * @param degrees 順時針的角度。
     */
    fun rotate(degrees: Float) {
        graphics.pose().rotate(Math.toRadians(degrees.toDouble()).toFloat())
    }

    /**
     * 畫出疊在先前內容上方的一層。離開後不得再畫應該被這一層蓋住的內容。
     *
     * @param depth 往前的距離。數值較大的層在上方。
     * @param draw 畫出這一層。
     */
    @Suppress("UNUSED_PARAMETER")
    fun layer(depth: Float, draw: () -> Unit) {
        graphics.nextStratum()
        draw()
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
        tint = Tint(brightness = brightness, opacity = opacity)
        try {
            draw()
        } finally {
            tint = outer
        }
    }

    /**
     * 套用目前的著色。
     *
     * @param color 原本的顏色。
     * @return 著色後的顏色。
     */
    internal fun applyTint(color: Int): Int = tint?.let { ARGB.multiply(color, ARGB.colorFromFloat(it.opacity, it.brightness, it.brightness, it.brightness)) } ?: color

    /**
     * 文字實際使用的顏色。
     *
     * @param color 呼叫端指定的顏色。幾乎完全透明時視為沒有指定不透明度，改為不透明。
     * @return 著色後的顏色。
     */
    private fun textColor(color: Int): Int = applyTint(if (color and OPACITY_MASK == 0) color or OPAQUE else color)

    /**
     * 之後的內容只畫出範圍內的部分，以 [disableScissor] 結束。範圍以畫面座標指定，不受平移與縮放影響。
     *
     * @param left 左界。
     * @param top 上界。
     * @param right 右界（不含）。
     * @param bottom 下界（不含）。
     */
    fun enableScissor(left: Int, top: Int, right: Int, bottom: Int) {
        graphics.pose().pushMatrix()
        graphics.pose().identity()
        graphics.enableScissor(left, top, right, bottom)
        graphics.pose().popMatrix()
    }

    /**
     * 依目前的平移與縮放開始裁切，以 [disableScissor] 結束。
     *
     * @param left 左界。
     * @param top 上界。
     * @param right 右界（不含）。
     * @param bottom 下界（不含）。
     */
    fun enablePoseScissor(left: Int, top: Int, right: Int, bottom: Int) {
        val start = graphics.pose().transformPosition(left.toFloat(), top.toFloat(), Vector2f())
        val end = graphics.pose().transformPosition(right.toFloat(), bottom.toFloat(), Vector2f())
        enableScissor(start.x.roundToInt(), start.y.roundToInt(), end.x.roundToInt(), end.y.roundToInt())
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
    fun fill(left: Int, top: Int, right: Int, bottom: Int, color: Int) = graphics.fill(left, top, right, bottom, applyTint(color))

    /**
     * 畫出一像素寬的外框。
     *
     * @param x 左界。
     * @param y 上界。
     * @param width 寬度。
     * @param height 高度。
     * @param color 顏色。
     */
    fun renderOutline(x: Int, y: Int, width: Int, height: Int, color: Int) = graphics.outline(x, y, width, height, applyTint(color))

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
        graphics.text(font, text, x, y, textColor(color), shadow)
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
        graphics.text(font, text, x, y, textColor(color), shadow)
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
        graphics.text(font, text, x, y, textColor(color), shadow)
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
    fun drawCenteredString(font: Font, text: String, centerX: Int, y: Int, color: Int) = graphics.centeredText(font, text, centerX, y, textColor(color))

    /**
     * 畫出水平置中的一行文字。
     *
     * @param font 字型。
     * @param text 文字。
     * @param centerX 水平中心。
     * @param y 上界。
     * @param color 顏色。
     */
    fun drawCenteredString(font: Font, text: Component, centerX: Int, y: Int, color: Int) = graphics.centeredText(font, text, centerX, y, textColor(color))

    /**
     * 畫出水平置中的一行文字。
     *
     * @param font 字型。
     * @param text 文字。
     * @param centerX 水平中心。
     * @param y 上界。
     * @param color 顏色。
     */
    fun drawCenteredString(font: Font, text: FormattedCharSequence, centerX: Int, y: Int, color: Int) = graphics.centeredText(font, text, centerX, y, textColor(color))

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
    fun blit(texture: Identifier, x: Int, y: Int, u: Int, v: Int, width: Int, height: Int) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, u.toFloat(), v.toFloat(), width, height, DEFAULT_TEXTURE_SIZE, DEFAULT_TEXTURE_SIZE, applyTint(WHITE))
    }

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
     * @param translucent 圖片是否有半透明的部分。這個版本的圖片一律混色，不影響結果。
     */
    @Suppress("UNUSED_PARAMETER")
    fun blit(
        texture: Identifier,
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
        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            texture,
            x,
            y,
            u,
            v,
            width,
            height,
            regionWidth,
            regionHeight,
            textureWidth,
            textureHeight,
            applyTint(WHITE),
        )
    }

    /**
     * 畫出物品圖示，邊長 16 像素。
     *
     * @param stack 物品。
     * @param x 左界。
     * @param y 上界。
     */
    fun renderItem(stack: ItemStack, x: Int, y: Int) = graphics.item(stack, x, y)

    /**
     * 畫出物品圖示上的數量與耐久度。
     *
     * @param font 字型。
     * @param stack 物品。
     * @param x 圖示的左界。
     * @param y 圖示的上界。
     */
    fun renderItemDecorations(font: Font, stack: ItemStack, x: Int, y: Int) = graphics.itemDecorations(font, stack, x, y)

    /**
     * 畫出游標停在物品欄格子上的亮色，邊長 16 像素。
     *
     * @param x 左界。
     * @param y 上界。
     */
    fun renderSlotHighlight(x: Int, y: Int) = graphics.blitSprite(
        RenderPipelines.GUI_TEXTURED,
        SLOT_HIGHLIGHT,
        x - SLOT_HIGHLIGHT_MARGIN,
        y - SLOT_HIGHLIGHT_MARGIN,
        SLOT_HIGHLIGHT_SIZE,
        SLOT_HIGHLIGHT_SIZE,
    )

    /**
     * 畫出單行提示框。
     *
     * @param font 字型。
     * @param text 提示文字。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     */
    fun renderTooltip(font: Font, text: Component, mouseX: Int, mouseY: Int) = renderTooltip(font, listOf(text.visualOrderText), mouseX, mouseY)

    /**
     * 畫出已經換行的提示框。
     *
     * @param font 字型。
     * @param lines 各行文字。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     */
    fun renderTooltip(font: Font, lines: List<FormattedCharSequence>, mouseX: Int, mouseY: Int) = renderTooltip(font, lines, DefaultTooltipPositioner.INSTANCE, mouseX, mouseY)

    /**
     * 在指定的位置畫出已經換行的提示框。
     *
     * @param font 字型。
     * @param lines 各行文字。
     * @param positioner 決定位置的方式。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     */
    fun renderTooltip(font: Font, lines: List<FormattedCharSequence>, positioner: ClientTooltipPositioner, mouseX: Int, mouseY: Int) {
        if (graphics.pose().equals(Matrix3x2f(), 0f)) {
            // 原版在整個畫面畫完之後才畫這個提示框，後面的內容不會蓋住它。
            graphics.setTooltipForNextFrame(font, lines, positioner, mouseX, mouseY, true)
        } else {
            graphics.nextStratum()
            graphics.tooltip(font, lines.map(ClientTooltipComponent::create), mouseX, mouseY, positioner, null)
        }
    }

    /**
     * 畫出多行提示框，每個元素一行。
     *
     * @param font 字型。
     * @param lines 各行文字。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     */
    fun renderComponentTooltip(font: Font, lines: List<Component>, mouseX: Int, mouseY: Int) = renderTooltip(font, lines.map(Component::getVisualOrderText), mouseX, mouseY)

    /**
     * 畫出提示框的底，文字由呼叫端另外畫。
     *
     * @param x 文字範圍的左界。
     * @param y 文字範圍的上界。
     * @param width 文字範圍的寬度。
     * @param height 文字範圍的高度。
     */
    fun renderTooltipBackground(x: Int, y: Int, width: Int, height: Int) = TooltipRenderUtil.extractTooltipBackground(graphics, x, y, width, height, null)

    /**
     * 一段內容的著色。
     *
     * @property brightness 亮度。
     * @property opacity 不透明度。
     */
    private data class Tint(val brightness: Float, val opacity: Float)

    private companion object {
        /** 沒有指定圖片大小時的寬度與高度。 */
        const val DEFAULT_TEXTURE_SIZE = 256

        /** 不改變顏色。 */
        const val WHITE = -1

        /** 顏色中代表不透明度的部分。最低兩個位元不計，與舊版原版文字的判斷相同。 */
        const val OPACITY_MASK = 0xFC000000.toInt()

        /** 完全不透明。 */
        const val OPAQUE = 0xFF000000.toInt()

        /** 原版物品欄格子的亮框。 */
        val SLOT_HIGHLIGHT: Identifier = Identifier.withDefaultNamespace("container/slot_highlight_front")

        /** 亮框超出格子的寬度。 */
        const val SLOT_HIGHLIGHT_MARGIN = 4

        /** 亮框的邊長。 */
        const val SLOT_HIGHLIGHT_SIZE = 24
    }
}
