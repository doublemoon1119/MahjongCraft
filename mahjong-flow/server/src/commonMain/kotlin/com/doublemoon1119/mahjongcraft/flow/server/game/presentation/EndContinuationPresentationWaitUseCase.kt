package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.round.isSameRoundAs

/**
 * 移除 [PendingGameTransition.AwaitContinuationPresentation]，讓和牌後的續打開始。
 *
 * - 只處理與讀到時同一局、仍掛著同一次等待的對局，不改變桌況與開著的規則選擇。
 * - 在同一筆交易內淘汰等待之前的所有決策計時（含保存的基本思考時間）並移除等待。續打的決策在移除後由下一次校正重新計時並
 *   同步給玩家，不沿用和牌之前的計時，也不會因它到期而被代打。
 * - 場地不可用時不移除。
 * - 移除後，續打的規則選擇與摸打從這時起可以操作。
 *
 * @property gameRepository 讀取權威狀態的載入代數。
 * @property timerManager 淘汰等待之前的決策計時並移除等待。
 */
class EndContinuationPresentationWaitUseCase(
    private val gameRepository: GameRepository,
    private val timerManager: GameDecisionTimerManager,
) {
    /**
     * 移除 [wait]。
     *
     * @param round 讀到 [wait] 時的對局，只用它的場地、場次、局序與開局世代辨認同一局。
     * @param wait 要移除的等待。
     * @param loadGeneration 讀到 [wait] 或採用它時權威狀態的載入代數。交易以這個值核對，讀檔後重現的相同等待不處理。
     * @return 確實移除時為 true。對局已不再掛著這一次等待時為 false，不改變對局與計時。
     */
    suspend operator fun invoke(round: Game, wait: PendingGameTransition.AwaitContinuationPresentation, loadGeneration: Long): Boolean {
        val stillWaiting = { game: Game ->
            gameRepository.loadGeneration() == loadGeneration && game.isSameRoundAs(round) && game.pendingTransition == wait
        }
        return timerManager.retireAll(round.id) { game -> if (stillWaiting(game)) game.copy(pendingTransition = null) else null }
    }
}
