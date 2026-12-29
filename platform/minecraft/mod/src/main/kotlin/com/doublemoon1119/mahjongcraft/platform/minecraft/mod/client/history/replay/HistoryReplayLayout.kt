package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryPageFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout

/**
 * 牌譜回放畫面的版面。
 *
 * - 寬視窗：左邊是場景與下緣的交易說明，右欄上方是視角與手牌選擇器、下方是交易列表。
 *   場景下方是進度條與播放控制列，最底下是四格按鈕。
 * - 窄視窗：場景佔滿寬度，選擇器疊在場景左上角，交易列表由標題列旁的按鈕叫出、疊在場景右側。
 * - 矮視窗：放不下選擇器與交易列表時只保留場景、進度條、播放控制列與底部四格按鈕，交易說明與選擇器不顯示。
 * - 全螢幕：場景佔滿整個視窗，進度條與播放控制列疊在場景底部，交易說明與其他控制項不顯示。
 *
 * @property fullscreen 是否為全螢幕版面。
 * @property playbackOnly 是否為只保留播放控制的矮視窗版面。
 * @property wide 是否為寬視窗版面。
 * @property scene 場景範圍。
 * @property caption 目前交易說明。
 * @property viewSelector 視角選擇器。
 * @property handSelector 手牌選擇器。
 * @property visibilityButton 開啟可見性子頁的按鈕，與音效按鈕左右並排成一列。
 * @property soundsButton 開啟音效子頁的按鈕。
 * @property selectorLabelWidth 選擇器左側標籤的寬度。
 * @property list 需要捲動時的交易列表範圍，不含捲軸。窄視窗為疊在場景上的範圍。
 * @property listScrollbarX 交易列表捲軸的左界。
 * @property listToggle 窄視窗叫出交易列表的按鈕。寬視窗為 null。
 * @property progress 進度條範圍。
 * @property controls 播放控制列的範圍。
 * @property footerTop 底部四格按鈕的上界。
 * @property speedSelectorWidth 速度選擇器的寬度。
 * @property fullscreenToggle 場景右上角切換全螢幕的按鈕。
 * @property controlBar 全螢幕時疊在場景底部、包住進度條與播放控制列的範圍。一般版面為 null。
 */
internal data class HistoryReplayLayout(
    val fullscreen: Boolean,
    val playbackOnly: Boolean,
    val wide: Boolean,
    val scene: HistoryScreenLayout.Bounds,
    val caption: HistoryScreenLayout.Bounds,
    val viewSelector: HistoryScreenLayout.Bounds,
    val handSelector: HistoryScreenLayout.Bounds,
    val visibilityButton: HistoryScreenLayout.Bounds,
    val soundsButton: HistoryScreenLayout.Bounds,
    val selectorLabelWidth: Int,
    val list: HistoryScreenLayout.Bounds,
    val listScrollbarX: Int,
    val listToggle: HistoryScreenLayout.Bounds?,
    val progress: HistoryScreenLayout.Bounds,
    val controls: HistoryScreenLayout.Bounds,
    val footerTop: Int,
    val speedSelectorWidth: Int,
    val fullscreenToggle: HistoryScreenLayout.Bounds,
    val controlBar: HistoryScreenLayout.Bounds?,
) {
    /**
     * 播放控制列中一顆按鈕的範圍。
     *
     * @param index 由左至右的第幾顆，0 到 4：第一筆、上一筆、播放、下一筆、最後一筆。
     * @return 按鈕範圍。
     */
    fun controlButton(index: Int): HistoryScreenLayout.Bounds {
        val x = controls.x + (0 until index).sumOf { controlButtonWidth(it) + CONTROL_GAP }
        return HistoryScreenLayout.Bounds(x = x, y = controls.y, width = controlButtonWidth(index), height = controls.height)
    }

    /** 是否顯示交易說明、視角與手牌選擇器、可見性與音效按鈕。 */
    val sideControlsShown: Boolean
        get() = !fullscreen && !playbackOnly

    /**
     * 交易列表是否顯示。
     *
     * @param listOpen 窄視窗的交易列表是否已叫出。
     * @return 寬視窗或已叫出時為 true。全螢幕與矮視窗版面不顯示。
     */
    fun listShown(listOpen: Boolean): Boolean = sideControlsShown && (wide || listOpen)

    /**
     * 交易列各自的範圍。不需要捲動時沒有捲軸，交易列延伸到捲軸的位置，與上方的控制項對齊。
     *
     * @param contentHeight 全部交易列的高度。
     * @return 交易列的範圍。
     */
    fun listRows(contentHeight: Int): HistoryScreenLayout.Bounds = if (contentHeight > list.height) list else list.copy(width = listScrollbarX + VerticalScrollbar.WIDTH - list.x)

    /**
     * 拖曳中的列表捲軸是否仍要跟著游標移動。列表隱藏後，先前開始的拖曳不再捲動它。
     *
     * @param dragging 是否正在拖曳列表捲軸。
     * @param listOpen 窄視窗的交易列表是否已叫出。
     * @return 正在拖曳而且列表仍顯示時為 true。
     */
    fun listDragActive(dragging: Boolean, listOpen: Boolean): Boolean = dragging && listShown(listOpen)

    /** 播放控制按鈕右側、計數文字的左界。 */
    val counterX: Int
        get() = controlButton(CONTROL_BUTTONS - 1).right + COUNTER_GAP

    /**
     * 速度選擇器的範圍，靠右對齊。
     *
     * @return 選擇器範圍。
     */
    fun speedSelector(): HistoryScreenLayout.Bounds = HistoryScreenLayout.Bounds(
        x = controls.right - speedSelectorWidth,
        y = controls.y,
        width = speedSelectorWidth,
        height = controls.height,
    )

    /**
     * 一顆播放控制按鈕的寬度。播放鍵較寬。
     *
     * @param index 由左至右的第幾顆。
     * @return 寬度。
     */
    private fun controlButtonWidth(index: Int): Int = if (index == PLAY_BUTTON_INDEX) PLAY_BUTTON_WIDTH else FormScreenLayout.BUTTON_HEIGHT

    /** 版面尺寸。 */
    companion object {
        /** 寬視窗版面的最小寬度。 */
        const val WIDE_MIN_WIDTH: Int = 420

        /** 播放控制按鈕數。 */
        const val CONTROL_BUTTONS: Int = 5

        /** 播放鍵在控制列中的位置。 */
        const val PLAY_BUTTON_INDEX: Int = 2

        /** 播放鍵的寬度。 */
        const val PLAY_BUTTON_WIDTH: Int = 26

        /** 控制按鈕之間的距離。 */
        const val CONTROL_GAP: Int = 2

        /** 控制按鈕與計數文字的距離。 */
        const val COUNTER_GAP: Int = 6

        /** 交易說明的高度。 */
        const val CAPTION_HEIGHT: Int = 14

        /** 進度條的高度，包含標記的高度。 */
        const val PROGRESS_HEIGHT: Int = 8

        /** 各區塊之間的距離。 */
        const val GAP: Int = 4

        /** 寬視窗右欄寬度佔內容寬度的比例。 */
        const val SIDE_RATIO: Double = 0.32

        /** 寬視窗右欄上方、交易列表之前的控制項列數：視角、手牌、可見性與音效。 */
        const val SIDE_CONTROL_ROWS: Int = 3

        /** 寬視窗右欄的最小寬度。 */
        const val SIDE_MIN_WIDTH: Int = 130

        /** 寬視窗右欄的最大寬度。 */
        const val SIDE_MAX_WIDTH: Int = 200

        /** 窄視窗疊在場景上的選擇器高度。 */
        const val COMPACT_SELECTOR_HEIGHT: Int = 16

        /** 窄視窗疊在場景上的選擇器寬度。 */
        const val COMPACT_SELECTOR_WIDTH: Int = 76

        /** 窄視窗交易列表的最大寬度。 */
        const val COMPACT_LIST_MAX_WIDTH: Int = 160

        /** 窄視窗交易列表至少要有的寬度，放不下時改用只保留播放控制的版面。 */
        const val COMPACT_LIST_MIN_WIDTH: Int = 64

        /** 窄視窗叫出交易列表按鈕的寬度。 */
        const val LIST_TOGGLE_WIDTH: Int = 64

        /** 全螢幕切換按鈕的邊長。 */
        const val FULLSCREEN_TOGGLE_SIZE: Int = 16

        /** 交易列表至少要有的高度，放不下時改用只保留播放控制的版面。 */
        const val MIN_LIST_HEIGHT: Int = FormScreenLayout.BUTTON_HEIGHT

        /** 沒有顯示的控制項使用的範圍。 */
        private val HIDDEN = HistoryScreenLayout.Bounds(x = 0, y = 0, width = 0, height = 0)

        /**
         * 場景右上角全螢幕切換按鈕的位置。
         *
         * @param scene 場景範圍。
         * @return 按鈕範圍。
         */
        private fun fullscreenToggle(scene: HistoryScreenLayout.Bounds): HistoryScreenLayout.Bounds = HistoryScreenLayout.Bounds(
            x = scene.right - GAP - FULLSCREEN_TOGGLE_SIZE,
            y = scene.y + GAP,
            width = FULLSCREEN_TOGGLE_SIZE,
            height = FULLSCREEN_TOGGLE_SIZE,
        )

        /**
         * 左右並排的可見性與音效按鈕中的一顆，兩顆平分整列。
         *
         * @param row 整列的範圍。
         * @param index 0 是左邊的可見性，1 是右邊的音效。
         * @return 按鈕範圍。
         */
        private fun settingsButton(row: HistoryScreenLayout.Bounds, index: Int): HistoryScreenLayout.Bounds {
            val leftWidth = (row.width - GAP) / 2
            return if (index == 0) row.copy(width = leftWidth) else row.copy(x = row.x + leftWidth + GAP, width = row.width - leftWidth - GAP)
        }

        /**
         * 全螢幕版面：場景佔滿整個視窗，進度條與播放控制列疊在場景底部。不顯示交易說明。
         *
         * @param width 視窗寬度。
         * @param height 視窗高度。
         * @param speedSelectorWidth 速度選擇器完整顯示最寬選項所需的寬度。
         * @return 版面。
         */
        fun fullscreen(width: Int, height: Int, speedSelectorWidth: Int): HistoryReplayLayout {
            val margin = FormScreenLayout.REGULAR_MARGIN
            val left = margin
            val right = (width - margin).coerceAtLeast(left)
            val controlsY = (height - margin - FormScreenLayout.BUTTON_HEIGHT).coerceAtLeast(0)
            val progress = HistoryScreenLayout.Bounds(x = left, y = (controlsY - GAP - PROGRESS_HEIGHT).coerceAtLeast(0), width = right - left, height = PROGRESS_HEIGHT)
            val scene = HistoryScreenLayout.Bounds(x = 0, y = 0, width = width, height = height)
            val barTop = (progress.y - GAP).coerceAtLeast(0)
            return HistoryReplayLayout(
                fullscreen = true,
                playbackOnly = false,
                wide = false,
                scene = scene,
                caption = HIDDEN,
                viewSelector = HIDDEN,
                handSelector = HIDDEN,
                visibilityButton = HIDDEN,
                soundsButton = HIDDEN,
                selectorLabelWidth = 0,
                list = HIDDEN,
                listScrollbarX = 0,
                listToggle = null,
                progress = progress,
                controls = HistoryScreenLayout.Bounds(x = left, y = controlsY, width = right - left, height = FormScreenLayout.BUTTON_HEIGHT),
                footerTop = height,
                speedSelectorWidth = speedSelectorWidth,
                fullscreenToggle = fullscreenToggle(scene),
                controlBar = HistoryScreenLayout.Bounds(x = 0, y = barTop, width = width, height = height - barTop),
            )
        }

        /**
         * 依視窗大小排出版面。
         *
         * @param width 視窗寬度。
         * @param height 視窗高度。
         * @param labelWidth 選擇器標籤文字的最大寬度。
         * @param speedSelectorWidth 速度選擇器完整顯示最寬選項所需的寬度。
         * @return 版面。
         */
        fun measure(width: Int, height: Int, labelWidth: Int, speedSelectorWidth: Int): HistoryReplayLayout {
            val frame = HistoryPageFrame(windowWidth = width, windowHeight = height)
            val left = frame.contentLeft
            val right = frame.contentRight
            val top = FormScreenLayout.TITLE_BOTTOM
            val controlsY = (frame.footerTop - GAP * 2 - FormScreenLayout.BUTTON_HEIGHT).coerceAtLeast(top)
            val controls = HistoryScreenLayout.Bounds(x = left, y = controlsY, width = right - left, height = FormScreenLayout.BUTTON_HEIGHT)
            val progress = HistoryScreenLayout.Bounds(x = left, y = (controlsY - GAP - PROGRESS_HEIGHT).coerceAtLeast(top), width = right - left, height = PROGRESS_HEIGHT)
            val captionY = (progress.y - GAP - CAPTION_HEIGHT).coerceAtLeast(top)
            val wide = width >= WIDE_MIN_WIDTH
            val labelSpace = labelWidth + GAP
            // 窄視窗的交易列表從選擇器右邊開始，叫出時不蓋住選擇器。
            val compactSelectorRight = left + GAP + labelSpace + COMPACT_SELECTOR_WIDTH
            val compactListWidth = minOf((right - left) / 2, COMPACT_LIST_MAX_WIDTH, right - compactSelectorRight)
            val sideFits = if (wide) {
                captionY + CAPTION_HEIGHT - (top + (FormScreenLayout.BUTTON_HEIGHT + GAP) * SIDE_CONTROL_ROWS) >= MIN_LIST_HEIGHT
            } else {
                // 疊在場景上的三列選擇器要在場景內，叫出的交易列表也要有最小高度。
                captionY - top >= GAP * 4 + COMPACT_SELECTOR_HEIGHT * 3 &&
                    captionY - top - GAP * 3 - FULLSCREEN_TOGGLE_SIZE >= MIN_LIST_HEIGHT &&
                    compactListWidth >= COMPACT_LIST_MIN_WIDTH
            }
            if (!sideFits) {
                return playbackOnly(
                    top = top,
                    left = left,
                    right = right,
                    progress = progress,
                    controls = controls,
                    footerTop = frame.footerTop,
                    speedSelectorWidth = speedSelectorWidth,
                )
            }
            return if (wide) {
                val sideWidth = ((right - left) * SIDE_RATIO).toInt().coerceIn(SIDE_MIN_WIDTH, SIDE_MAX_WIDTH)
                val sideLeft = right - sideWidth
                val sceneRight = sideLeft - GAP * 2
                val listTop = top + (FormScreenLayout.BUTTON_HEIGHT + GAP) * SIDE_CONTROL_ROWS
                val scrollbarX = right - VerticalScrollbar.WIDTH
                val scene = HistoryScreenLayout.Bounds(x = left, y = top, width = sceneRight - left, height = (captionY - top).coerceAtLeast(0))
                val settingsRow = HistoryScreenLayout.Bounds(
                    x = sideLeft,
                    y = top + (FormScreenLayout.BUTTON_HEIGHT + GAP) * 2,
                    width = sideWidth,
                    height = FormScreenLayout.BUTTON_HEIGHT,
                )
                HistoryReplayLayout(
                    fullscreen = false,
                    playbackOnly = false,
                    wide = true,
                    scene = scene,
                    caption = HistoryScreenLayout.Bounds(x = left, y = captionY, width = sceneRight - left, height = CAPTION_HEIGHT),
                    viewSelector = HistoryScreenLayout.Bounds(x = sideLeft + labelSpace, y = top, width = sideWidth - labelSpace, height = FormScreenLayout.BUTTON_HEIGHT),
                    handSelector = HistoryScreenLayout.Bounds(
                        x = sideLeft + labelSpace,
                        y = top + FormScreenLayout.BUTTON_HEIGHT + GAP,
                        width = sideWidth - labelSpace,
                        height = FormScreenLayout.BUTTON_HEIGHT,
                    ),
                    visibilityButton = settingsButton(row = settingsRow, index = 0),
                    soundsButton = settingsButton(row = settingsRow, index = 1),
                    selectorLabelWidth = labelWidth,
                    list = HistoryScreenLayout.Bounds(
                        x = sideLeft,
                        y = listTop,
                        width = (scrollbarX - GAP - sideLeft).coerceAtLeast(1),
                        height = (captionY + CAPTION_HEIGHT - listTop).coerceAtLeast(0),
                    ),
                    listScrollbarX = scrollbarX,
                    listToggle = null,
                    progress = progress,
                    controls = controls,
                    footerTop = frame.footerTop,
                    speedSelectorWidth = speedSelectorWidth,
                    fullscreenToggle = fullscreenToggle(scene),
                    controlBar = null,
                )
            } else {
                val sceneWidth = right - left
                val sceneHeight = (captionY - top).coerceAtLeast(0)
                val listWidth = compactListWidth
                val scrollbarX = right - GAP - VerticalScrollbar.WIDTH
                val scene = HistoryScreenLayout.Bounds(x = left, y = top, width = sceneWidth, height = sceneHeight)
                val settingsRow = HistoryScreenLayout.Bounds(
                    x = left + GAP,
                    y = top + GAP * 3 + COMPACT_SELECTOR_HEIGHT * 2,
                    width = labelSpace + COMPACT_SELECTOR_WIDTH,
                    height = COMPACT_SELECTOR_HEIGHT,
                )
                HistoryReplayLayout(
                    fullscreen = false,
                    playbackOnly = false,
                    wide = false,
                    scene = scene,
                    caption = HistoryScreenLayout.Bounds(x = left, y = captionY, width = sceneWidth, height = CAPTION_HEIGHT),
                    viewSelector = HistoryScreenLayout.Bounds(x = left + GAP + labelSpace, y = top + GAP, width = COMPACT_SELECTOR_WIDTH, height = COMPACT_SELECTOR_HEIGHT),
                    handSelector = HistoryScreenLayout.Bounds(
                        x = left + GAP + labelSpace,
                        y = top + GAP * 2 + COMPACT_SELECTOR_HEIGHT,
                        width = COMPACT_SELECTOR_WIDTH,
                        height = COMPACT_SELECTOR_HEIGHT,
                    ),
                    visibilityButton = settingsButton(row = settingsRow, index = 0),
                    soundsButton = settingsButton(row = settingsRow, index = 1),
                    selectorLabelWidth = labelWidth,
                    list = HistoryScreenLayout.Bounds(
                        x = right - listWidth + GAP,
                        // 列表從場景右上角的全螢幕按鈕下方開始。
                        y = top + GAP * 2 + FULLSCREEN_TOGGLE_SIZE,
                        width = (scrollbarX - GAP - (right - listWidth + GAP)).coerceAtLeast(1),
                        height = (sceneHeight - GAP * 3 - FULLSCREEN_TOGGLE_SIZE).coerceAtLeast(0),
                    ),
                    listScrollbarX = scrollbarX,
                    listToggle = HistoryScreenLayout.Bounds(x = right - LIST_TOGGLE_WIDTH, y = FormScreenLayout.TITLE_Y - GAP, width = LIST_TOGGLE_WIDTH, height = COMPACT_SELECTOR_HEIGHT),
                    progress = progress,
                    controls = controls,
                    footerTop = frame.footerTop,
                    speedSelectorWidth = speedSelectorWidth,
                    fullscreenToggle = fullscreenToggle(scene),
                    controlBar = null,
                )
            }
        }

        /**
         * 矮視窗版面：場景佔滿進度條上方的空間，不顯示交易說明、選擇器與交易列表。
         *
         * @param top 內容上界。
         * @param left 內容左界。
         * @param right 內容右界。
         * @param progress 進度條範圍。
         * @param controls 播放控制列範圍。
         * @param footerTop 底部四格按鈕的上界。
         * @param speedSelectorWidth 速度選擇器完整顯示最寬選項所需的寬度。
         * @return 版面。
         */
        private fun playbackOnly(
            top: Int,
            left: Int,
            right: Int,
            progress: HistoryScreenLayout.Bounds,
            controls: HistoryScreenLayout.Bounds,
            footerTop: Int,
            speedSelectorWidth: Int,
        ): HistoryReplayLayout {
            val scene = HistoryScreenLayout.Bounds(x = left, y = top, width = right - left, height = (progress.y - GAP - top).coerceAtLeast(0))
            return HistoryReplayLayout(
                fullscreen = false,
                playbackOnly = true,
                wide = false,
                scene = scene,
                caption = HIDDEN,
                viewSelector = HIDDEN,
                handSelector = HIDDEN,
                visibilityButton = HIDDEN,
                soundsButton = HIDDEN,
                selectorLabelWidth = 0,
                list = HIDDEN,
                listScrollbarX = 0,
                listToggle = null,
                progress = progress,
                controls = controls,
                footerTop = footerTop,
                speedSelectorWidth = speedSelectorWidth,
                fullscreenToggle = fullscreenToggle(scene),
                controlBar = null,
            )
        }
    }
}
