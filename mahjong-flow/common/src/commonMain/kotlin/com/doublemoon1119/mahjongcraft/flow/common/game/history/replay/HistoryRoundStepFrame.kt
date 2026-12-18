package com.doublemoon1119.mahjongcraft.flow.common.game.history.replay

/**
 * 一筆交易中依序呈現的一段桌面，供回放依序播放。
 *
 * @property state 這一段的桌況。位置為所屬的交易；牌目錄是交易宣告完新牌後的目錄，結算結果沿用交易前的結果。
 *   本身不再帶中間段落。
 * @property sortedSeats 這一段整理手牌的玩家初始座位。
 */
data class HistoryRoundStepFrame(
    val state: HistoryRoundState,
    val sortedSeats: Set<Int>,
)
