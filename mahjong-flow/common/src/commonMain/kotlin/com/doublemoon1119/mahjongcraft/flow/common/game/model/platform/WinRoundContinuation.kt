package com.doublemoon1119.mahjongcraft.flow.common.game.model.platform

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import kotlin.uuid.Uuid
/**
 * 驗證並將 [WinRoundDirective.ContinueRound] 套用到 [state]，回傳套用後的新 [TableState]。
 *
 * @param state 套用此延續決策前的桌況。
 * @param winnerPlayerIds 這次胡牌的所有贏家，不論是否離場，例如胡牌後仍留在牌局中的贏家也算。
 * @return 套用新完成玩家及下一位行動玩家後的桌況。階段改回下一位玩家等摸牌，每位贏家記上
 *   [WinRoundDirective.ContinueRound.winnerHand]。
 * @throws IllegalArgumentException [newlyFinishedPlayerIds] 內含不屬於這場對局、或已經是 finished 的玩家。
 * 或套用後將導致所有玩家皆 finished（resolver 遇到這種終止條件應改回傳 [WinRoundDirective.EndRound]）。
 * 或 [nextPlayerId] 不屬於這場對局、或套用後仍是 finished，或 [winnerPlayerIds] 是空的或不屬於這場對局。
 */
@MahjongCraftPlatformApi
fun WinRoundDirective.ContinueRound.applyTo(state: TableState, winnerPlayerIds: Set<Uuid>): TableState {
    val playerIds = state.players.mapTo(mutableSetOf()) { it.id }
    require(winnerPlayerIds.isNotEmpty() && playerIds.containsAll(winnerPlayerIds)) { "winnerPlayerIds must be players of this table: $winnerPlayerIds" }
    require(newlyFinishedPlayerIds.all { it in playerIds }) {
        "newlyFinishedPlayerIds must belong to this table: $newlyFinishedPlayerIds"
    }
    require(newlyFinishedPlayerIds.none { it in state.finishedPlayerIds }) {
        "newlyFinishedPlayerIds must not already be finished: $newlyFinishedPlayerIds"
    }
    val updatedFinishedPlayerIds = state.finishedPlayerIds + newlyFinishedPlayerIds
    require(updatedFinishedPlayerIds.size < state.playerCount) {
        "ContinueRound must leave at least one active player; return EndRound instead once the end condition is met"
    }
    require(nextPlayerId in playerIds && nextPlayerId !in updatedFinishedPlayerIds) {
        "nextPlayerId must be an active player on this table: $nextPlayerId"
    }
    return state.copy(
        players = state.players.map { player ->
            if (player.id in winnerPlayerIds) player.copy(components = player.components.with(BuiltInPlayerComponents.WINNER_HAND, winnerHand)) else player
        },
        finishedPlayerIds = updatedFinishedPlayerIds,
        currentPlayerIndex = state.players.indexOfFirst { it.id == nextPlayerId },
        turnPhase = TurnPhase.AwaitingDraw,
    )
}
