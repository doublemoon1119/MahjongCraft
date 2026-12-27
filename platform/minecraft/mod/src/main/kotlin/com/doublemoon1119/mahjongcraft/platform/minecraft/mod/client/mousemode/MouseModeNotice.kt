package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time.RealTimeClientMonotonicClock
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * 滑鼠模式中顯示幾秒的提示。
 *
 * 原版快捷欄上方的訊息會壓在鏡頭前面的手牌上，所以畫在手牌與按鈕的上方，並加上底框。
 *
 * @property clock 計算顯示多久的時鐘。
 */
internal class MouseModeNotice(private val clock: RealTimeClientMonotonicClock) {
    /** 目前的提示與開始顯示的時間。沒有時為 null。 */
    private var shown: Pair<Component, Duration>? = null

    /**
     * 顯示一則提示，取代還在顯示的。
     *
     * @param text 提示的文字。
     */
    fun show(text: Component) {
        shown = text to clock.now()
    }

    /** 不再顯示提示。 */
    fun clear() {
        shown = null
    }

    /**
     * 畫出目前的提示，水平置中。太寬時換行。
     *
     * @param context 本幀繪製環境。
     * @param bottom 提示的下界。
     */
    fun render(context: GuiGraphics, bottom: Int) {
        val (text, since) = shown ?: return
        val opacity = opacityAt(clock.now() - since)
        if (opacity <= 0f) return clear()
        val font = Minecraft.getInstance().font
        val lines = font.split(text, context.guiWidth() - (PADDING + MARGIN) * 2)
        val width = lines.maxOf(font::width) + PADDING * 2
        val height = lines.size * ROW_HEIGHT - ROW_GAP + PADDING * 2
        val left = (context.guiWidth() - width) / 2
        val top = (bottom - height).coerceAtLeast(MARGIN)
        context.pose().pushPose()
        context.pose().translate(0f, 0f, NOTICE_Z)
        RenderSystem.enableBlend()
        context.setColor(1f, 1f, 1f, opacity)
        context.fillBackground(InterfaceBackground.WORLD_PLAYER_INFO, left, top, left + width, top + height, BACKGROUND)
        lines.forEachIndexed { index, line ->
            context.drawString(font, line, (context.guiWidth() - font.width(line)) / 2, top + PADDING + index * ROW_HEIGHT, TEXT_COLOR)
        }
        context.setColor(1f, 1f, 1f, 1f)
        context.pose().popPose()
    }

    internal companion object {
        /** 完整顯示多久。 */
        private val HOLD_DURATION: Duration = 3.seconds

        /** 淡出多久。 */
        private val FADE_DURATION: Duration = 400.milliseconds

        /** 文字的顏色。 */
        private const val TEXT_COLOR: Int = 0xFFFFFFFF.toInt()

        /** 底框的顏色。 */
        private const val BACKGROUND: Int = 0xC0101418.toInt()

        /** 文字與底框邊緣的距離。 */
        private const val PADDING: Int = 5

        /** 底框與畫面邊緣至少多遠。 */
        private const val MARGIN: Int = 6

        /** 一行的高度。 */
        private const val ROW_HEIGHT: Int = 10

        /** 最後一行下方不需要的空白。 */
        private const val ROW_GAP: Int = 2

        /** 畫在手牌分析與按鈕的前面。 */
        private const val NOTICE_Z: Float = 300f

        /**
         * 提示的不透明度。
         *
         * @param elapsed 開始顯示後過了多久。
         * @return 1 為完整顯示，0 為已經結束。
         */
        fun opacityAt(elapsed: Duration): Float = (1 - (elapsed - HOLD_DURATION) / FADE_DURATION).coerceIn(0.0, 1.0).toFloat()
    }
}
