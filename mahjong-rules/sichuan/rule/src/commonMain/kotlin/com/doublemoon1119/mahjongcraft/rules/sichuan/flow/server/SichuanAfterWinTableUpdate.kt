package com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPlayerTileAreaIds
import kotlin.uuid.Uuid

/** 和牌後本局繼續時，在回到摸打之前整理桌況。 */
internal object SichuanAfterWinTableUpdate {
    /**
     * 記下下一局的莊家，並補上還沒移動的自摸牌。可以重複套用。
     *
     * @param tableState 和牌結算與後續決策都已套用的桌況。
     * @return 整理後的桌況。
     */
    fun apply(tableState: TableState): TableState = setAsideRemainingSelfDrawnWins(recordNextDealer(tableState))

    /**
     * 這局還沒記下莊家時，記下這次和牌決定的下一局莊家。已經記下的莊家不會改。
     *
     * @param tableState 目前桌況。
     * @return 記下莊家後的桌況。
     */
    private fun recordNextDealer(tableState: TableState): TableState {
        if (tableState.components[SichuanTableComponents.NEXT_DEALER] != null) return tableState
        val dealer = nextDealer(tableState) ?: return tableState
        return tableState.copy(components = tableState.components.with(SichuanTableComponents.NEXT_DEALER, dealer))
    }

    /**
     * 依最近一次和牌決定下一局莊家：只有一人和牌時是和牌者，一炮多響時是點炮者。
     *
     * @param tableState 目前桌況。
     * @return 下一局莊家。找不到和牌時為 null。
     */
    fun nextDealer(tableState: TableState): Uuid? {
        val winners = tableState.players.filter { player ->
            val last = player.actionHistory.lastOrNull()
            last == GameAction.Tsumo || last is GameAction.Ron
        }
        val single = winners.singleOrNull() ?: return winners.firstNotNullOfOrNull { winner ->
            val ron = winner.actionHistory.last() as? GameAction.Ron ?: return@firstNotNullOfOrNull null
            tableState.players.firstOrNull { player -> player.discardPile.entries.any { it.tile.id == ron.tileId } }?.id
        }
        return single.id
    }

    /**
     * 把仍在牌局中、剛自摸的玩家還留在摸牌位的牌移到面前。
     *
     * 和牌張由對局流程在這一步之前移走。0.4.0 的存檔沒有保存要移動的和牌張，停在這一步時由這裡補上，否則這張牌會併入手牌。
     *
     * @param tableState 目前桌況。
     * @return 移牌後的桌況。沒有留在摸牌位的和牌張時維持原樣。
     */
    private fun setAsideRemainingSelfDrawnWins(tableState: TableState): TableState = tableState.copy(
        players = tableState.players.map { player ->
            val won = player.hand.lastDrawn
            if (!tableState.isPlayerActive(player.id) || player.actionHistory.lastOrNull() != GameAction.Tsumo || won == null) return@map player
            val area = player.tileAreas[SichuanPlayerTileAreaIds.WON_TILES]?.tiles.orEmpty()
            player.copy(
                hand = player.hand.copy(lastDrawn = null),
                tileAreas = player.tileAreas.withArea(SichuanPlayerTileAreaIds.WON_TILES, area + won),
            )
        },
    )
}
