package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel

import net.minecraft.client.gui.Font
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 世界面板上明細條列的共用樣式，例如一位玩家各項收付原因與分數。
 *
 * - 明細的原因名稱比一般文字暗一階；數字與總數同色，總數另以粗體區分。
 * - 名稱與靠右對齊的數字之間以淡色點線相連，眼睛不會對錯行。
 */
internal object WorldPanelBreakdownStyle {
    /** 明細條列每項前的符號。 */
    const val BULLET: String = "• "

    /** 點線與兩側文字之間的最小空隙。 */
    const val LEADER_GAP: Float = 4f

    /** 點線的 RGB 顏色。 */
    const val LEADER_RGB: Int = 0x6A6A6A

    /** 點線一個單位的文字。 */
    private const val LEADER_UNIT: String = ". "

    /** 明細往灰色混合的比例。 */
    private const val DIM_PROGRESS: Float = 0.35f

    /** 明細往這個灰色混合。 */
    private const val DIM_TARGET_RGB: Int = 0x8A8A8A

    /**
     * 將一般文字的顏色調暗一階，給明細的原因名稱使用。
     *
     * @param rgb 原本的 RGB 顏色。
     * @return 調暗後的 RGB 顏色。
     */
    fun dim(rgb: Int): Int {
        /**
         * 混合單一色彩頻道。
         *
         * @param shift 色彩頻道的位元位移。
         * @return 混合後的頻道值。
         */
        fun channel(shift: Int): Int {
            val from = (rgb shr shift) and 0xFF
            val to = (DIM_TARGET_RGB shr shift) and 0xFF
            return (from + (to - from) * DIM_PROGRESS).roundToInt()
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /**
     * 填滿指定寬度的點線文字。點線靠右，最後一點貼近右側的數字。
     *
     * @param font 量測文字寬度的字型。
     * @param width 可用寬度，已扣除兩側空隙。
     * @return 點線文字。放不下任何一點時為空字串。
     */
    fun leader(font: Font, width: Float): String {
        val unitWidth = font.width(LEADER_UNIT)
        if (unitWidth <= 0 || width <= 0f) return ""
        return LEADER_UNIT.repeat(floor(width / unitWidth).toInt()).trimEnd()
    }
}
