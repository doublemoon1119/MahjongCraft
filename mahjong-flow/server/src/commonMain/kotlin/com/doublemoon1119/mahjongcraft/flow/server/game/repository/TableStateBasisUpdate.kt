package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.AppliedActionScoring
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.accounting.RoundAccountingRecording.withActionPayments
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.ExhaustedWallRecording
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 同 [GameRepository.updateConcluding]，另外把交易讀到的局與決策修訂交給 [block]，讓它回報的結果能指出依據的局面。
 *
 * - 經 [GameRepository.updateGameConcluding] 寫入，守門、歷史、決策修訂與本局收尾的登記都相同。
 * - 只改變桌況、[Game.concludedWinSettlement] 與 [Game.roundAccounting]，對局的其他欄位不變。
 * - 對局不存在時 [block] 收到兩個 null，回傳的桌況不會建立新的對局。
 * - [block] 不改變桌況、回報這次依據的 [GameError.WallExhausted] 時，同一筆寫入掛上
 *   [PendingGameTransition.ResolveExhaustedWall]，結果照常回傳，見 [ExhaustedWallRecording]。
 *
 * @param R 成功結果的型別。
 * @param gameId 欲更新的遊戲唯一識別碼。
 * @param history 同 [GameRepository.updateConcluding]。
 * @param afterReleased 同 [GameRepository.updateGame]。
 * @param concludedWinSettlement 從成功結果取出這筆寫入以和牌結束本局時建立的結算，寫進 [Game.concludedWinSettlement]。
 *   回傳 null 時保留原值。
 * @param actionPayments 從成功結果取出這筆寫入依先後套用的即時收付，記進本局的分數變化紀錄（[Game.roundAccounting]）。
 * @param block 根據目前的桌況與它的依據計算欲寫入的桌況與回傳結果。回傳 null 的桌況代表移除。
 * @return [block] 的結果與憑據。
 */
internal suspend fun <R> GameRepository.updateTableStateWithBasis(
    gameId: Uuid,
    history: (TableState?, TableState?, Outcome<R, GameError>) -> List<HistoryEventDraft> = { _, _, _ -> emptyList() },
    afterReleased: (Game?, Outcome<R, GameError>) -> (() -> Unit)? = { _, _ -> null },
    concludedWinSettlement: (R) -> WinSettlementPresentationRequest? = { null },
    actionPayments: (R) -> List<AppliedActionScoring> = { emptyList() },
    block: suspend (TableState?, RoundDecisionBasis?) -> Pair<TableState?, Outcome<R, GameError>>,
): ConcludingWrite<Outcome<R, GameError>> = updateGameConcluding(
    gameId = gameId,
    history = { previous, next, result -> history(previous?.tableState, next?.tableState, result) },
    afterReleased = afterReleased,
    exhaustedWall = ::reportedExhaustedWall,
) { game ->
    val (nextTableState, result) = block(game?.tableState, game?.let(RoundDecisionBasis::of))
    val success = (result as? Outcome.Success)?.value
    val settlement = success?.let(concludedWinSettlement)
    val payments = success?.let(actionPayments).orEmpty()
    val nextGame = if (game == null) {
        null
    } else {
        nextTableState?.let { state ->
            game.copy(tableState = state, concludedWinSettlement = settlement ?: game.concludedWinSettlement).withActionPayments(payments)
        }
    }
    nextGame to result
}

/**
 * 取出結果回報的牌山已摸完。
 *
 * @param outcome 命令的結果。
 * @return 回報的 [GameError.WallExhausted]。不是時為 null。
 */
internal fun reportedExhaustedWall(outcome: Outcome<*, GameError>): GameError.WallExhausted? = (outcome as? Outcome.Error)?.error as? GameError.WallExhausted
