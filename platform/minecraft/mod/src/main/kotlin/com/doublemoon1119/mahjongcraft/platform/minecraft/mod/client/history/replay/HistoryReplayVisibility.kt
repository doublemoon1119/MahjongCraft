package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

/**
 * 牌譜回放場景中各項顯示的設定，在同一次牌譜瀏覽中沿用，換局、換一場也不重設。
 *
 * 人物與玩家資訊依玩家的初始座位記錄。沒有改過的項目使用預設值：人物自動，其他除了自由視角的本局資訊與玩家資訊都顯示。
 * 本局資訊與玩家資訊在自由視角與某一家的視角分開設定，改其中一種不影響另一種。
 */
internal class HistoryReplayVisibility {
    /** 改過的人物顯示方式，依初始座位。 */
    private val figures = mutableMapOf<Int, HistoryReplayVisibilityOption>()

    /** 自由視角的本局資訊與玩家資訊，浮在牌桌上方，預設隱藏。 */
    val freePanels = HistoryReplayPanelVisibility(shownByDefault = false)

    /** 某一家的視角的本局資訊與玩家資訊，與滑鼠模式旁觀時一樣固定在畫面上，預設顯示。 */
    val seatPanels = HistoryReplayPanelVisibility(shownByDefault = true)

    /** 是否畫出桌面局況面板。 */
    var tableStatus: Boolean = DEFAULT_TABLE_STATUS

    /** 是否畫出桌上物件。 */
    var tableProps: Boolean = DEFAULT_TABLE_PROPS

    /** 是否畫出牌牆。不畫時，牌牆中翻開的牌仍留在桌上。 */
    var wall: Boolean = DEFAULT_WALL

    /** 是否把立著的透明牌投影到桌面上。 */
    var tileProjection: Boolean = DEFAULT_TILE_PROJECTION

    /** 是否把牌河中摸切的牌調暗。 */
    var drawnDiscards: Boolean = DEFAULT_DRAWN_DISCARDS

    /** 是否在玩家資訊中列出聽的牌，包含振聽等狀態。 */
    var waits: Boolean = DEFAULT_WAITS

    /** 是否把會放銃的手牌染紅。 */
    var dealInTiles: Boolean = DEFAULT_DEAL_IN_TILES

    /** 是否播放胡牌特效。不播放時它的聲音也不播放。 */
    var winEffect: Boolean = DEFAULT_WIN_EFFECT

    /**
     * 一種視角能調整的項目是否都是預設值，包含各視角共用的項目。
     *
     * @param panels 該視角的面板，[freePanels] 或 [seatPanels]。
     * @return 都是預設值時為 true。
     */
    fun isDefault(panels: HistoryReplayPanelVisibility): Boolean = figures.isEmpty() &&
        panels.isDefault &&
        tableStatus == DEFAULT_TABLE_STATUS &&
        tableProps == DEFAULT_TABLE_PROPS &&
        wall == DEFAULT_WALL &&
        tileProjection == DEFAULT_TILE_PROJECTION &&
        drawnDiscards == DEFAULT_DRAWN_DISCARDS &&
        waits == DEFAULT_WAITS &&
        dealInTiles == DEFAULT_DEAL_IN_TILES &&
        winEffect == DEFAULT_WIN_EFFECT

    /**
     * 一家人物的顯示方式。
     *
     * @param seat 初始座位。
     * @return 顯示方式。
     */
    fun figure(seat: Int): HistoryReplayVisibilityOption = figures[seat] ?: DEFAULT_FIGURE

    /**
     * 設定一家人物的顯示方式。
     *
     * @param seat 初始座位。
     * @param visibility 顯示方式。
     */
    fun setFigure(seat: Int, visibility: HistoryReplayVisibilityOption) {
        if (visibility == DEFAULT_FIGURE) figures.remove(seat) else figures[seat] = visibility
    }

    /**
     * 一種視角能調整的項目恢復預設值，包含各視角共用的項目。另一種視角的面板不變。
     *
     * @param panels 該視角的面板，[freePanels] 或 [seatPanels]。
     */
    fun reset(panels: HistoryReplayPanelVisibility) {
        figures.clear()
        panels.reset()
        tableStatus = DEFAULT_TABLE_STATUS
        tableProps = DEFAULT_TABLE_PROPS
        wall = DEFAULT_WALL
        tileProjection = DEFAULT_TILE_PROJECTION
        drawnDiscards = DEFAULT_DRAWN_DISCARDS
        waits = DEFAULT_WAITS
        dealInTiles = DEFAULT_DEAL_IN_TILES
        winEffect = DEFAULT_WIN_EFFECT
    }

    /** 各項目的預設值。 */
    companion object {
        /** 人物的預設顯示方式。 */
        val DEFAULT_FIGURE: HistoryReplayVisibilityOption = HistoryReplayVisibilityOption.AUTO

        /** 桌面局況面板預設畫出。 */
        const val DEFAULT_TABLE_STATUS: Boolean = true

        /** 桌上物件預設畫出。 */
        const val DEFAULT_TABLE_PROPS: Boolean = true

        /** 牌牆預設畫出。 */
        const val DEFAULT_WALL: Boolean = true

        /** 透明牌預設投影。 */
        const val DEFAULT_TILE_PROJECTION: Boolean = true

        /** 摸切的牌預設調暗。 */
        const val DEFAULT_DRAWN_DISCARDS: Boolean = true

        /** 聽的牌預設列出。 */
        const val DEFAULT_WAITS: Boolean = true

        /** 會放銃的手牌預設染紅。 */
        const val DEFAULT_DEAL_IN_TILES: Boolean = true

        /** 胡牌特效預設播放。 */
        const val DEFAULT_WIN_EFFECT: Boolean = true
    }
}
