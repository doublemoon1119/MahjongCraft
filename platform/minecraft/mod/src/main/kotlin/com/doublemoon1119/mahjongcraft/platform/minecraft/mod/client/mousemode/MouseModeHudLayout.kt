package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.hudCoordinate
import net.minecraft.client.gui.navigation.ScreenRectangle

/**
 * 滑鼠模式各個 HUD 在畫面上的位置，依玩家設定的比例計算。
 *
 * @property screenWidth 畫面寬度。
 * @property screenHeight 畫面高度。
 * @property config 玩家設定的位置。
 */
internal class MouseModeHudLayout(
    private val screenWidth: Int,
    private val screenHeight: Int,
    private val config: MouseModeHudLayoutConfig,
) {
    /**
     * 一個 HUD 的範圍。與已經放好的東西重疊時往下讓開，下方放不下時留在原位。
     *
     * @param element 要放的 HUD。
     * @param width 寬度。
     * @param height 高度。
     * @param occupied 已經放好的東西。
     * @return HUD 的範圍。
     */
    fun place(element: MouseModeHudElement, width: Int, height: Int, occupied: List<ScreenRectangle> = emptyList()): ScreenRectangle {
        val (x, y) = config.positionOf(element)
        val preferred = ScreenRectangle(hudCoordinate(x, screenWidth, width), hudCoordinate(y, screenHeight, height), width, height)
        var area = preferred
        occupied.sortedBy(ScreenRectangle::top).forEach { other ->
            if (area.overlaps(other)) area = ScreenRectangle(area.left(), other.bottom() + GAP, width, height)
        }
        return if (area.bottom() <= screenHeight) area else preferred
    }

    /**
     * 操作按鈕與倒數的位置。
     *
     * - 按鈕靠右對齊排成一列，跳過在最右邊。放不下時往上加一列，上方也不夠時整組往下移。
     * - 倒數的位置與按鈕多寡無關，沒有按鈕時也在同一個地方。按鈕碰到倒數時往左讓開。
     * - 玩家沒有調整過位置時，按鈕的右側對齊最右邊那張立牌的右側，倒數的左側對齊摸牌位置的左側。
     *   調整過或沒有移動手牌時使用設定的位置。
     * - 兩者都不擋住手牌。
     *
     * @param widths 由左至右各個按鈕的寬度，跳過以外的按鈕。
     * @param skipWidth 跳過按鈕的寬度。不能跳過時為 null。
     * @param hand 移到鏡頭前面的手牌。沒有移動手牌時為 null。
     * @return 按鈕與倒數的位置。
     */
    fun actions(widths: List<Int>, skipWidth: Int?, hand: MouseModeHandArea?): MouseModeActionLayout {
        val maximumBottom = hand?.top?.minus(GAP) ?: screenHeight
        val row = hand?.takeUnless { isMoved(MouseModeHudElement.ACTIONS) }
            ?.let { ScreenRectangle(it.right - ACTIONS_WIDTH, maximumBottom - ACTION_HEIGHT, ACTIONS_WIDTH, ACTION_HEIGHT) }
            ?: place(MouseModeHudElement.ACTIONS, ACTIONS_WIDTH, ACTION_HEIGHT).raisedTo(maximumBottom)
        // 與按鈕的中間同高。
        val countdown = hand?.takeUnless { isMoved(MouseModeHudElement.COUNTDOWN) }
            ?.let { ScreenRectangle(it.drawnLeft, maximumBottom - (ACTION_HEIGHT + COUNTDOWN_HEIGHT) / 2, COUNTDOWN_WIDTH, COUNTDOWN_HEIGHT) }
            ?: place(MouseModeHudElement.COUNTDOWN, COUNTDOWN_WIDTH, COUNTDOWN_HEIGHT).raisedTo(maximumBottom)
        val all = listOfNotNull(skipWidth) + widths.reversed()
        // 上方不夠放時整組往下移，直到每一列都在畫面中或碰到手牌。
        val placed = generateSequence(row.top()) { it + 1 }
            .takeWhile { it == row.top() || it + ACTION_HEIGHT <= maximumBottom }
            .map { rows(all, row.right(), it, countdown) }
            .let { candidates -> candidates.firstOrNull { areas -> areas.all { it.top() >= 0 } } ?: candidates.last() }
        val skip = if (skipWidth == null) null else placed.first()
        return MouseModeActionLayout(
            buttons = placed.drop(if (skipWidth == null) 0 else 1).reversed(),
            skip = skip,
            countdown = countdown,
            row = row,
            textBottom = placed.minOfOrNull { it.top() - GAP } ?: row.bottom(),
        )
    }

    /**
     * 由右往左排列按鈕，一列放不下時往上加一列。
     *
     * @param widths 由右至左各個按鈕的寬度。
     * @param rowRight 每一列的右界。
     * @param firstTop 第一列的上界。
     * @param countdown 倒數的範圍，按鈕不蓋住它。
     * @return 由右至左各個按鈕的範圍，可能超出畫面上方。
     */
    private fun rows(widths: List<Int>, rowRight: Int, firstTop: Int, countdown: ScreenRectangle): List<ScreenRectangle> {
        var top = firstTop
        var right = rowRight
        return widths.map { width ->
            right = rightBeside(countdown, top, ACTION_HEIGHT, right)
            while (right - width < MARGIN && right < rowRight) {
                top -= ROW_STEP
                right = rightBeside(countdown, top, ACTION_HEIGHT, rowRight)
            }
            ScreenRectangle((right - width).coerceAtLeast(0), top, width, ACTION_HEIGHT).also { right -= width + GAP }
        }
    }

    /**
     * 靠右對齊的東西避開倒數後的右界。
     *
     * @param countdown 倒數的範圍。
     * @param top 要放的東西的上界。
     * @param height 要放的東西的高度。
     * @param right 原本的右界。
     * @return 與倒數不在同一高度，或已經在它左邊時為原本的右界。否則為倒數的左側。
     */
    fun rightBeside(countdown: ScreenRectangle, top: Int, height: Int, right: Int): Int {
        val sameHeight = top < countdown.bottom() && top + height > countdown.top()
        return if (sameHeight && right > countdown.left()) countdown.left() - GAP else right
    }

    /**
     * 玩家是否調整過一個 HUD 的位置。
     *
     * @param element 要查詢的 HUD。
     * @return 與預設位置不同時為 true。
     */
    private fun isMoved(element: MouseModeHudElement): Boolean = config.positionOf(element) != DEFAULT_POSITIONS.positionOf(element)

    /** 下界超過指定高度時往上移，但不超出畫面。 */
    private fun ScreenRectangle.raisedTo(maximumBottom: Int): ScreenRectangle = ScreenRectangle(left(), top().coerceAtMost(maximumBottom - height()).coerceAtLeast(0), width(), height())

    /** 兩個範圍是否重疊。 */
    private fun ScreenRectangle.overlaps(other: ScreenRectangle): Boolean = left() < other.right() && right() > other.left() && top() < other.bottom() && bottom() > other.top()

    internal companion object {
        /** 預設的位置。 */
        private val DEFAULT_POSITIONS = MouseModeHudLayoutConfig()

        /** 相鄰的東西之間的距離。 */
        const val GAP: Int = 4

        /** 按鈕與畫面左緣至少多遠。 */
        private const val MARGIN: Int = 6

        /** 位置設定以這個寬度計算操作按鈕，按鈕靠右對齊。 */
        const val ACTIONS_WIDTH: Int = 240

        /** 操作按鈕的高度。 */
        const val ACTION_HEIGHT: Int = 32

        /** 相鄰兩列按鈕的間隔。 */
        private const val ROW_STEP: Int = ACTION_HEIGHT + GAP

        /** 位置設定以這個寬度計算倒數，數字靠左對齊。 */
        const val COUNTDOWN_WIDTH: Int = 90

        /** 倒數的高度。 */
        const val COUNTDOWN_HEIGHT: Int = 20
    }
}
