package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.hudCoordinate
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.abs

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
     * 一個 HUD 的範圍。與已經放好的東西重疊時往下讓開，下方放不下時留在原位，或改為往上讓開。
     *
     * @param element 要放的 HUD。
     * @param width 寬度。
     * @param height 高度。
     * @param occupied 已經放好的東西。
     * @param movesUp 下方放不下時是否改為往上讓開，上方也放不下時才留在原位。
     * @return HUD 的範圍。
     */
    fun place(element: MouseModeHudElement, width: Int, height: Int, occupied: List<ScreenRectangle> = emptyList(), movesUp: Boolean = false): ScreenRectangle {
        val preferred = preferredArea(element, width, height)
        var area = preferred
        occupied.sortedBy(ScreenRectangle::top).forEach { other ->
            if (area.overlaps(other)) area = ScreenRectangle(area.left(), other.bottom() + GAP, width, height)
        }
        if (area.bottom() <= screenHeight) return area
        if (!movesUp) return preferred
        val above = occupied.sortedByDescending(ScreenRectangle::bottom).fold(preferred) { raised, other ->
            if (raised.overlaps(other)) ScreenRectangle(raised.left(), other.top() - GAP - height, width, height) else raised
        }
        return if (above.top() >= 0) above else preferred
    }

    /**
     * 各家資訊的範圍，彼此讓開，也讓開已經放好的東西。
     *
     * - 可以往上讓開時由下往上放，最下面的先佔住底部，上面的才不會夾在中間而放不下。
     *   往旁邊讓開比較近時改為往旁邊讓開，例如右邊與對面的兩家在窄的畫面上相碰時。
     * - 空間不足以同時讓開 [avoided] 時改為不讓開它們，優先讓各家的資訊彼此不重疊。
     *
     * @param elements 要放的各家，依序為使用的位置設定與高度。
     * @param width 每一家相同的寬度。
     * @param occupied 已經放好的東西。
     * @param movesUp 下方放不下時是否改為往上讓開。
     * @param avoided 有空間時才讓開的東西。
     * @return 各家的範圍，順序與 [elements] 相同。
     */
    fun placePlayers(
        elements: List<Pair<MouseModeHudElement, Int>>,
        width: Int,
        occupied: List<ScreenRectangle>,
        movesUp: Boolean,
        avoided: List<ScreenRectangle> = emptyList(),
    ): List<ScreenRectangle> {
        val order = if (movesUp) elements.indices.sortedByDescending { config.positionOf(elements[it].first).second } else elements.indices.toList()

        fun placeAround(obstacles: List<ScreenRectangle>): List<ScreenRectangle> {
            val placed = obstacles.toMutableList()
            val areas = order.associateWith { index ->
                val (element, height) = elements[index]
                val vertical = place(element = element, width = width, height = height, occupied = placed.toList(), movesUp = movesUp)
                (if (movesUp) nearer(vertical, sideways(element, width, height, placed), preferredArea(element, width, height), placed) else vertical).also { placed += it }
            }
            return elements.indices.map(areas::getValue)
        }

        val areas = placeAround(occupied + avoided)
        if (avoided.isEmpty()) return areas
        val fits = areas.withIndex().none { (index, area) -> (occupied + areas.drop(index + 1)).any { it.overlaps(area) } }
        return if (fits) areas else placeAround(occupied)
    }

    /** 一個 HUD 沒有讓開別的東西時的範圍。 */
    private fun preferredArea(element: MouseModeHudElement, width: Int, height: Int): ScreenRectangle {
        val (x, y) = config.positionOf(element)
        return ScreenRectangle(hudCoordinate(x, screenWidth, width), hudCoordinate(y, screenHeight, height), width, height)
    }

    /**
     * 一個 HUD 往左或往右讓開已經放好的東西後的範圍，高度不變。
     *
     * @param element 要放的 HUD。
     * @param width 寬度。
     * @param height 高度。
     * @param occupied 已經放好的東西。
     * @return 離原本位置最近、在畫面內而且不與任何東西重疊的範圍。沒有這樣的位置時為 null。
     */
    private fun sideways(element: MouseModeHudElement, width: Int, height: Int, occupied: List<ScreenRectangle>): ScreenRectangle? {
        val preferred = preferredArea(element, width, height)
        return occupied.filter { it.overlaps(preferred) }
            .flatMap { listOf(it.left() - GAP - width, it.right() + GAP) }
            .map { ScreenRectangle(it, preferred.top(), width, height) }
            .filter { area -> area.left() >= 0 && area.right() <= screenWidth && occupied.none { it.overlaps(area) } }
            .minByOrNull { abs(it.left() - preferred.left()) }
    }

    /**
     * 上下讓開與左右讓開中，不與別的東西重疊而且離原本位置較近的範圍。
     *
     * @param vertical 往上或往下讓開後的範圍，可能還是重疊。
     * @param sideways 往左或往右讓開後的範圍。沒有時為 null。
     * @param preferred 原本的位置。
     * @param occupied 已經放好的東西。
     * @return 選用的範圍。
     */
    private fun nearer(vertical: ScreenRectangle, sideways: ScreenRectangle?, preferred: ScreenRectangle, occupied: List<ScreenRectangle>): ScreenRectangle {
        if (sideways == null || occupied.none { it.overlaps(preferred) }) return vertical
        if (occupied.any { it.overlaps(vertical) }) return sideways
        return if (abs(sideways.left() - preferred.left()) < abs(vertical.top() - preferred.top())) sideways else vertical
    }

    /**
     * 操作按鈕與倒數的位置。
     *
     * - 按鈕靠右對齊排成一列，跳過在最右邊。放不下時往上加一列，上方也不夠時整組往下移。
     * - 倒數的位置與按鈕多寡無關，沒有按鈕時也在同一個地方。按鈕碰到倒數時往左讓開。
     * - 玩家沒有調整過位置時，按鈕的右側對齊最右邊那張立牌的右側，倒數的左側對齊摸牌位置的左側，右邊放不下時往左移。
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
        val countdown = hand?.takeUnless { isMoved(MouseModeHudElement.COUNTDOWN) }
            ?.let { ScreenRectangle(it.drawnLeft.coerceAtMost(screenWidth - COUNTDOWN_WIDTH), maximumBottom - COUNTDOWN_HEIGHT, COUNTDOWN_WIDTH, COUNTDOWN_HEIGHT) }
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
     * 手牌分析的位置。
     *
     * - 玩家沒有調整過位置時放在按鈕上方，右側對齊最右邊那張立牌的右側，太寬時往左延伸。沒有按鈕時也在同一個高度。
     * - 調整過或沒有移動手牌時使用設定的位置。
     * - 都不擋住手牌、按鈕、按鈕上方的說明文字與倒數，重疊時往上讓開，上方放不下時改到下方。
     *
     * @param width 面板寬度。
     * @param height 面板高度。
     * @param hand 移到鏡頭前面的手牌。沒有移動手牌時為 null。
     * @param actions 按鈕與倒數的位置。
     * @param texts 按鈕上方說明文字的範圍。沒有文字時為 null。
     * @return 面板的範圍。
     */
    fun analysis(width: Int, height: Int, hand: MouseModeHandArea?, actions: MouseModeActionLayout, texts: ScreenRectangle?): ScreenRectangle {
        val maximumBottom = hand?.top?.minus(GAP) ?: screenHeight
        val occupied = actions.buttons + listOfNotNull(actions.skip, actions.countdown, texts)
        val preferred = hand?.takeUnless { isMoved(MouseModeHudElement.HAND_ANALYSIS) }
            ?.let { ScreenRectangle((it.right - width).coerceAtLeast(0), (actions.row.top() - GAP - height).coerceAtLeast(0), width, height) }
            ?: place(MouseModeHudElement.HAND_ANALYSIS, width, height).raisedTo(maximumBottom)
        val above = occupied.sortedByDescending(ScreenRectangle::bottom).fold(preferred) { area, other ->
            if (area.overlaps(other)) area.raisedTo(other.top() - GAP) else area
        }
        if (occupied.none { it.overlaps(above) }) return above
        val below = occupied.sortedBy(ScreenRectangle::top).fold(preferred) { area, other ->
            if (area.overlaps(other)) ScreenRectangle(area.left(), other.bottom() + GAP, width, height) else area
        }
        return if (below.bottom() <= maximumBottom) below else above
    }

    /**
     * 按鈕上方說明文字的範圍。靠右對齊，避開倒數。
     *
     * @param actions 按鈕與倒數的位置。
     * @param width 最寬那一行的寬度。
     * @param height 所有行的高度。
     * @return 說明文字的範圍。
     */
    fun texts(actions: MouseModeActionLayout, width: Int, height: Int): ScreenRectangle {
        val top = actions.textBottom - height
        val right = rightBeside(actions.countdown, top, height, actions.row.right())
        return ScreenRectangle(right - width, top, width, height)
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
        const val ACTION_HEIGHT: Int = 38

        /** 相鄰兩列按鈕的間隔。 */
        private const val ROW_STEP: Int = ACTION_HEIGHT + GAP

        /** 位置設定以這個寬度計算倒數。實際的底框跟著數字縮短，靠左對齊。 */
        const val COUNTDOWN_WIDTH: Int = 122

        /** 倒數的高度，與按鈕相同。 */
        const val COUNTDOWN_HEIGHT: Int = ACTION_HEIGHT
    }
}
