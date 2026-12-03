package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 同 [GameRepository.updateConcluding]，另外把交易讀到的局與決策修訂交給 [block]，讓它回報的結果能指出依據的局面。
 *
 * - 經 [GameRepository.updateGameConcluding] 寫入，守門、歷史、決策修訂與本局收尾的登記都相同。
 * - 只改變桌況，對局的其他欄位不變。
 * - 對局不存在時 [block] 收到兩個 null，回傳的桌況不會建立新的對局。
 *
 * @param T 呼叫端自訂的回傳型別。
 * @param gameId 欲更新的遊戲唯一識別碼。
 * @param history 同 [GameRepository.updateConcluding]。
 * @param block 根據目前的桌況與它的依據計算欲寫入的桌況與回傳結果。回傳 null 的桌況代表移除。
 * @return [block] 的結果與憑據。
 */
internal suspend fun <T> GameRepository.updateTableStateWithBasis(
    gameId: Uuid,
    history: (TableState?, TableState?, T) -> List<HistoryEventDraft> = { _, _, _ -> emptyList() },
    block: suspend (TableState?, RoundDecisionBasis?) -> Pair<TableState?, T>,
): ConcludingWrite<T> = updateGameConcluding(
    gameId = gameId,
    history = { previous, next, result -> history(previous?.tableState, next?.tableState, result) },
) { game ->
    val (nextTableState, result) = block(game?.tableState, game?.let(RoundDecisionBasis::of))
    val nextGame = if (game == null) null else nextTableState?.let { game.copy(tableState = it) }
    nextGame to result
}
