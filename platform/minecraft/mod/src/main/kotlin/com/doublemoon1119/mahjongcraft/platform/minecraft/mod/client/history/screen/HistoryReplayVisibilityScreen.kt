package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayPanelVisibility
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayVisibility
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayVisibilityOption
import net.minecraft.network.chat.Component

/**
 * 開啟可見性畫面時回放場景的座位與視角。
 *
 * @property seats 各家的初始座位與名稱，依座位順序。
 * @property facedSeat 鏡頭正對的那一家的初始座位，不畫那一家的人物。自由視角或自己轉動過鏡頭時為 null。
 * @property seatView 是否為某一家的視角。本局資訊與玩家資訊的設定與自由視角分開。
 * @property wall 這一局是否砌牌牆。沒有砌時不列出牌牆的設定。
 * @property transparentTiles 這一局是否使用透明牌。沒有使用時不列出投影透明牌的設定。
 * @property viewLabel 目前視角的名稱。
 */
internal data class HistoryReplayVisibilityContext(
    val seats: List<Seat>,
    val facedSeat: Int?,
    val seatView: Boolean,
    val wall: Boolean,
    val transparentTiles: Boolean,
    val viewLabel: Component,
) {
    /**
     * 一家的初始座位與名稱。
     *
     * @property initialSeat 初始座位。
     * @property label 座位風與玩家名稱。
     */
    data class Seat(val initialSeat: Int, val label: Component)
}

/**
 * 牌譜回放的可見性子頁，分「人物」「遊戲面板」「桌上物件」「牌」「特效」五段。鏡頭正對的那一家的人物固定隱藏並停用。
 *
 * @param session 此畫面所屬的共用瀏覽 session。
 * @param replay 開啟此畫面的回放畫面，完成後回到它。
 * @property context 開啟時回放場景的座位與視角。
 */
internal class HistoryReplayVisibilityScreen(
    session: HistoryBrowseSession,
    replay: HistoryReplayScreen,
    private val context: HistoryReplayVisibilityContext,
) : HistoryReplaySettingsScreen(
    title = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY),
    session = session,
    replay = replay,
    subtitle = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_CURRENT_VIEW, context.viewLabel),
) {
    /** 顯示設定。 */
    private val visibility: HistoryReplayVisibility get() = session.replayVisibility

    /** 目前這種視角的本局資訊與玩家資訊設定。 */
    private val panels: HistoryReplayPanelVisibility get() = if (context.seatView) visibility.seatPanels else visibility.freePanels

    override val rows: List<HistoryReplaySettingRow> = buildList {
        add(heading(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_FIGURES))
        context.seats.forEach { add(figure(it)) }
        add(heading(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_PANELS))
        add(
            element = shownOrHidden(
                label = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_ROUND_INFO),
                descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_ROUND_INFO_DESCRIPTION,
                shown = { panels.roundInfo },
                show = { panels.roundInfo = it },
            ),
        )
        add(
            element = shownOrHidden(
                label = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_TABLE_STATUS),
                descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_TABLE_STATUS_DESCRIPTION,
                shown = { visibility.tableStatus },
                show = { visibility.tableStatus = it },
            ),
        )
        context.seats.forEach { add(playerInfo(it)) }
        add(heading(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_TABLE_PROPS))
        add(
            element = shownOrHidden(
                label = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_TABLE_PROPS),
                descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_TABLE_PROPS_DESCRIPTION,
                shown = { visibility.tableProps },
                show = { visibility.tableProps = it },
            ),
        )
        add(heading(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_TILES))
        if (context.wall) {
            add(
                element = shownOrHidden(
                    label = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_WALL),
                    descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_WALL_DESCRIPTION,
                    shown = { visibility.wall },
                    show = { visibility.wall = it },
                ),
            )
        }
        if (context.transparentTiles) {
            add(
                element = shownOrHidden(
                    label = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_TILE_PROJECTION),
                    descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_TILE_PROJECTION_DESCRIPTION,
                    shown = { visibility.tileProjection },
                    show = { visibility.tileProjection = it },
                ),
            )
        }
        add(
            element = shownOrHidden(
                label = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_DRAWN_DISCARDS),
                descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_DRAWN_DISCARDS_DESCRIPTION,
                shown = { visibility.drawnDiscards },
                show = { visibility.drawnDiscards = it },
            ),
        )
        add(
            element = shownOrHidden(
                label = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_WAITS),
                descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_WAITS_DESCRIPTION,
                shown = { visibility.waits },
                show = { visibility.waits = it },
            ),
        )
        add(
            element = shownOrHidden(
                label = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_DEAL_IN_TILES),
                descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_DEAL_IN_TILES_DESCRIPTION,
                shown = { visibility.dealInTiles },
                show = { visibility.dealInTiles = it },
            ),
        )
        add(heading(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_EFFECTS))
        add(
            element = shownOrHidden(
                label = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_WIN_EFFECT),
                descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_WIN_EFFECT_DESCRIPTION,
                shown = { visibility.winEffect },
                show = { visibility.winEffect = it },
            ),
        )
    }

    override val isDefault: Boolean get() = visibility.isDefault(panels)

    override fun reset() {
        visibility.reset(panels)
    }

    /**
     * 段落標題列。
     *
     * @param translationKey 標題的翻譯鍵。
     * @return 列。
     */
    private fun heading(translationKey: String): HistoryReplaySettingRow = HistoryReplaySettingRow.Heading(Component.translatable(translationKey))

    /**
     * 一家人物的列，有自動、顯示、半透明、隱藏。
     *
     * @param seat 座位。
     * @return 列。
     */
    private fun figure(seat: HistoryReplayVisibilityContext.Seat): HistoryReplaySettingRow = choice(
        label = seat.label,
        descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_FIGURE_DESCRIPTION,
        options = HistoryReplayVisibilityOption.entries,
        lockedReason = lockedReason(seat, MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_FIGURE_VIEWED),
        current = { if (isViewed(seat)) HistoryReplayVisibilityOption.HIDDEN else visibility.figure(seat.initialSeat) },
        select = { visibility.setFigure(seat.initialSeat, it) },
    )

    /**
     * 一家玩家資訊的列。
     *
     * @param seat 座位。
     * @return 列。
     */
    private fun playerInfo(seat: HistoryReplayVisibilityContext.Seat): HistoryReplaySettingRow = shownOrHidden(
        label = Component.translatable(MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_PLAYER_INFO, seat.label),
        descriptionKey = MinecraftHistoryScreenKeys.REPLAY_VISIBILITY_PLAYER_INFO_DESCRIPTION,
        shown = { panels.playerInfo(seat.initialSeat) },
        show = { panels.setPlayerInfo(seat.initialSeat, it) },
    )

    /**
     * 只有顯示與隱藏的列。
     *
     * @param label 名稱。
     * @param descriptionKey 說明的翻譯鍵。
     * @param shown 取得目前是否顯示。
     * @param show 套用是否顯示。
     * @return 列。
     */
    private fun shownOrHidden(
        label: Component,
        descriptionKey: String,
        shown: () -> Boolean,
        show: (Boolean) -> Unit,
    ): HistoryReplaySettingRow = choice(
        label = label,
        descriptionKey = descriptionKey,
        options = listOf(HistoryReplayVisibilityOption.SHOWN, HistoryReplayVisibilityOption.HIDDEN),
        lockedReason = null,
        current = { if (shown()) HistoryReplayVisibilityOption.SHOWN else HistoryReplayVisibilityOption.HIDDEN },
        select = { show(it == HistoryReplayVisibilityOption.SHOWN) },
    )

    /**
     * 選擇顯示方式的列。
     *
     * @param label 名稱。
     * @param descriptionKey 說明的翻譯鍵。
     * @param options 依顯示順序的顯示方式。
     * @param lockedReason 固定隱藏的原因。可以調整時為 null。
     * @param current 取得目前的顯示方式。
     * @param select 套用選的顯示方式。
     * @return 列。
     */
    private fun choice(
        label: Component,
        descriptionKey: String,
        options: List<HistoryReplayVisibilityOption>,
        lockedReason: Component?,
        current: () -> HistoryReplayVisibilityOption,
        select: (HistoryReplayVisibilityOption) -> Unit,
    ): HistoryReplaySettingRow = HistoryReplaySettingRow.Choice(
        label = label,
        description = Component.translatable(descriptionKey),
        options = options.map { Component.translatable(it.translationKey) },
        lockedReason = lockedReason,
        current = { options.indexOf(current()) },
        select = { select(options[it]) },
    )

    /**
     * 一家是否為目前視角所在的那一家。
     *
     * @param seat 座位。
     * @return 是時為 true。
     */
    private fun isViewed(seat: HistoryReplayVisibilityContext.Seat): Boolean = seat.initialSeat == context.facedSeat

    /**
     * 視角所在那一家固定隱藏的原因。
     *
     * @param seat 座位。
     * @param translationKey 原因的翻譯鍵。
     * @return 原因。可以調整時為 null。
     */
    private fun lockedReason(seat: HistoryReplayVisibilityContext.Seat, translationKey: String): Component? = if (isViewed(seat)) Component.translatable(translationKey) else null
}
