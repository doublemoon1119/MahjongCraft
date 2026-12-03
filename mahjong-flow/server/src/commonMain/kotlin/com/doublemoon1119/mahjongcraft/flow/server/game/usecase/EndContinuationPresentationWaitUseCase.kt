package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer

/**
 * 移除 [PendingGameTransition.AwaitContinuationPresentation]，讓和牌後的續打開始。
 *
 * - 只處理與讀到時同一局、仍掛著同一次等待的對局，不改變桌況與開著的規則選擇。
 * - 移除前先淘汰等待之前的所有決策計時（含保存的基本思考時間）。續打的決策在移除後由下一次校正重新計時並同步給玩家，
 *   不沿用和牌之前的計時，也不會因它到期而被代打。等待期間沒有決策權，兩步之間不會建立新的計時器。
 * - 移除後同步快照，續打的規則選擇與摸打從這時起可以操作。
 *
 * @property gameRepository 讀取與更新權威遊戲。
 * @property snapshotSynchronizer 移除後更新觀看者快照。
 * @property timerManager 淘汰等待之前的決策計時。
 */
class EndContinuationPresentationWaitUseCase(
    private val gameRepository: GameRepository,
    private val snapshotSynchronizer: GameSnapshotSynchronizer,
    private val timerManager: GameDecisionTimerManager,
) {
    /**
     * 移除 [wait]。
     *
     * @param round 讀到 [wait] 時的對局，只用它的場地、場次、局序與開局世代辨認同一局。
     * @param wait 要移除的等待。
     * @return 確實移除時為 true。對局已不再掛著這一次等待時為 false，不改變對局與計時。
     */
    suspend operator fun invoke(round: Game, wait: PendingGameTransition.AwaitContinuationPresentation): Boolean {
        val stillWaiting = { game: Game -> game.isSameRoundAs(round) && game.pendingTransition == wait }
        if (!timerManager.retireAll(round.id, stillWaiting)) return false
        val ended = gameRepository.updateGame(round.id) { game ->
            if (game == null || !stillWaiting(game)) return@updateGame game to false
            game.copy(pendingTransition = null) to true
        }
        if (ended) snapshotSynchronizer.syncAll(round.id)
        return ended
    }
}
