package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.covers
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 牌譜回放某一家的視角中，本局資訊與各家資訊的縮放。
 *
 * - 場景放得下時使用原本的大小，太小時縮小到放得下為止。
 * - 縮小後一個單位仍佔整數個像素，與調低遊戲的介面大小相同，文字與牌面保持清楚。
 * - 只依場景的大小決定，不看資訊的內容，回放途中大小不變。
 *
 * @property pixels 資訊的一個單位佔幾個像素。
 * @property guiScale 遊戲的介面大小，一個 GUI 單位佔幾個像素。
 */
internal data class HistoryReplaySeatPanelScale(private val pixels: Int, private val guiScale: Int) {
    /** 相對於原本大小的倍率。 */
    val factor: Float get() = pixels.toFloat() / guiScale

    /**
     * 將畫面上的範圍換成縮放前的座標，不超出原本的範圍。
     *
     * @param area 畫面上的範圍。
     * @return 縮放前的範圍。
     */
    fun inside(area: ScreenRectangle): ScreenRectangle = rectangle(
        left = ceil(area.left() * ratio).toInt(),
        top = ceil(area.top() * ratio).toInt(),
        right = floor(area.right() * ratio).toInt(),
        bottom = floor(area.bottom() * ratio).toInt(),
    )

    /**
     * 將畫面上的範圍換成縮放前的座標，包住原本的範圍。
     *
     * @param area 畫面上的範圍。
     * @return 縮放前的範圍。
     */
    fun around(area: ScreenRectangle): ScreenRectangle = rectangle(
        left = floor(area.left() * ratio).toInt(),
        top = floor(area.top() * ratio).toInt(),
        right = ceil(area.right() * ratio).toInt(),
        bottom = ceil(area.bottom() * ratio).toInt(),
    )

    /**
     * 將縮放前的範圍換成畫面上的座標，包住畫出來的範圍。
     *
     * @param area 縮放前的範圍。
     * @return 畫面上的範圍。
     */
    fun toScreen(area: ScreenRectangle): ScreenRectangle = rectangle(
        left = floor(area.left() / ratio).toInt(),
        top = floor(area.top() / ratio).toInt(),
        right = ceil(area.right() / ratio).toInt(),
        bottom = ceil(area.bottom() / ratio).toInt(),
    )

    /**
     * 畫面上的一點是否在縮放前的範圍中。
     *
     * @param area 縮放前的範圍。
     * @param x 畫面上的水平座標。
     * @param y 畫面上的垂直座標。
     * @return 在範圍中時為 true。
     */
    fun covers(area: ScreenRectangle, x: Double, y: Double): Boolean = area.covers(x * ratio, y * ratio)

    /** 一個 GUI 單位是縮放前的幾個單位。 */
    private val ratio: Double get() = guiScale.toDouble() / pixels

    /** 由四邊組成範圍。 */
    private fun rectangle(left: Int, top: Int, right: Int, bottom: Int): ScreenRectangle = ScreenRectangle(left, top, right - left, bottom - top)

    companion object {
        /** 原本的大小。 */
        val FULL = HistoryReplaySeatPanelScale(pixels = 1, guiScale = 1)

        /** 放得下全部資訊的最小寬度，左右兩側各一塊。 */
        const val MINIMUM_WIDTH: Int = 360

        /** 放得下全部資訊的最小高度。左側由上往下是本局資訊、上家與自己，後兩者可能列出立直與聽的牌，並且讓開畫面下方的手牌。 */
        const val MINIMUM_HEIGHT: Int = 300

        /**
         * 一個場景使用的縮放。
         *
         * @param width 場景的寬度。
         * @param height 場景的高度。
         * @param guiScale 遊戲的介面大小。
         * @return 放得下全部資訊的最大倍率。都放不下時為最小的倍率。
         */
        fun of(width: Int, height: Int, guiScale: Int): HistoryReplaySeatPanelScale {
            val pixels = (guiScale downTo 1).firstOrNull { width * guiScale >= MINIMUM_WIDTH * it && height * guiScale >= MINIMUM_HEIGHT * it } ?: 1
            return HistoryReplaySeatPanelScale(pixels = pixels, guiScale = guiScale)
        }
    }
}
