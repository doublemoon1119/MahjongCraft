package com.doublemoon1119.mahjongcraft.format.persistence.history.replay

import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayPlayerState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryTileReference
import com.doublemoon1119.mahjongcraft.logic.table.TilePose

/**
 * 宣告後等其他人決定要不要搶、還沒成立的槓或移出手牌的動作，在桌上擺出來的樣子。
 *
 * 保存的桌況在這段期間仍把牌算在手牌；對局中牌已經擺到副露或移出區，被搶和時也留在那裡。回放以這份擺法呈現，不把牌收回手牌。
 *
 * @property player 宣告者擺出這次宣告時的牌面。
 * @property tiles 已擺出、保存的桌況仍算在手牌的牌。
 * @property poses 擺出這次宣告時保存的共同姿態。
 */
internal class HistoryDeclaredTiles private constructor(
    private val player: HistoryReplayPlayerState,
    private val tiles: Set<HistoryTileReference>,
    private val poses: Map<HistoryTileReference, TilePose>,
) {
    /**
     * 把宣告擺出的樣子套到之後的位置。
     *
     * @param state 保存的桌況。
     * @return 宣告者的牌擺出來的桌況。這些牌已不全在宣告者手上時原樣回傳。
     */
    fun applyTo(state: HistoryRoundState): HistoryRoundState {
        val holder = state.players.first { it.initialSeatIndex == player.initialSeatIndex }
        if (!holder.heldTiles().containsAll(tiles)) return state
        val shown = holder.copy(handTiles = player.handTiles, melds = player.melds, lastDrawn = player.lastDrawn, tileAreas = player.tileAreas)
        return state.copy(
            players = state.players.map { if (it === holder) shown else it },
            tilePoses = state.tilePoses - tiles + poses.filterKeys { it in tiles },
        )
    }

    companion object {
        /**
         * 比較宣告那筆交易最後呈現的樣子與保存的桌況，找出已擺出的牌。
         *
         * @param shown 那筆交易最後呈現的桌面。
         * @param saved 那筆交易保存的桌況。
         * @return 擺出的樣子。沒有這種牌時為 null。
         */
        fun between(shown: HistoryRoundState, saved: HistoryRoundState): HistoryDeclaredTiles? = shown.players.firstNotNullOfOrNull { player ->
            val held = saved.players.first { it.initialSeatIndex == player.initialSeatIndex }.heldTiles()
            val placed = player.melds.flatMap { it.tiles } + player.tileAreas.flatMap { it.tiles }
            placed.filterTo(mutableSetOf()) { it in held }.takeIf { it.isNotEmpty() }?.let { HistoryDeclaredTiles(player, it, shown.tilePoses) }
        }

        /** 手牌與剛摸進的牌。 */
        private fun HistoryReplayPlayerState.heldTiles(): Set<HistoryTileReference> = (handTiles + listOfNotNull(lastDrawn)).toSet()
    }
}
