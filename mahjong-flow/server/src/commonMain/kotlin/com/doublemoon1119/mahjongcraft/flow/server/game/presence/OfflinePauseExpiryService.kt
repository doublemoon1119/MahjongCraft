package com.doublemoon1119.mahjongcraft.flow.server.game.presence

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.HeldAbort
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.HeldVenueWrite

/**
 * 中止因所有真人都離線而暫停太久的對局，由 [GameDecisionAvailabilityService.reconcileOrExpire] 在同一次持有的場地寫入內使用。
 *
 * - 暫停的累計時間（`Game.offlinePauseElapsed`）達到 [MatchAbsenceSettings.offlinePauseLimit] 時，以
 *   [GameAbortReasonIds.PLAYERS_OFFLINE] 中止，不計成績，參與者回到房間。
 * - 時限為 0 時不中止任何對局。已經結束的對局不處理。
 * - 中止的交易內再確認一次：仍是同一局、未結束、累計時間仍達到時限、所有真人仍離線，而且准許遊戲推進（見 [GameplayAdmission]）。
 *   判斷之後有人重新上線時不中止。
 *
 * @property gameRepository 讀取對局。
 * @property settings 暫停時限的伺服器設定。
 * @property offlinePause 判斷所有真人是否仍離線。
 * @property admission 遊戲推進的准許狀態。不准許時不中止。
 * @property abortGame 在持有的場地寫入內中止對局。
 */
class OfflinePauseExpiryService(
    private val gameRepository: GameRepository,
    private val settings: MatchAbsenceSettings,
    private val offlinePause: OfflineMatchPause,
    private val admission: GameplayAdmission,
    private val abortGame: AbortGameUseCase,
) {
    /**
     * 在持有的場地寫入內，暫停超過時限時中止這個場地的對局。
     *
     * @param held 持有中的場地寫入。
     * @return 已判定的中止，須在放開寫入之後完成。沒有超過時限時為 null。
     */
    internal suspend fun abortHeld(held: HeldVenueWrite): HeldAbort? {
        val limit = settings.offlinePauseLimit
        if (!limit.isPositive()) return null
        val game = gameRepository.getGame(held.venueId) ?: return null
        if (!isOverdue(game)) return null
        return abortGame.abortHeld(
            held = held.proof,
            basis = game,
            reasonId = GameAbortReasonIds.PLAYERS_OFFLINE,
            diagnostic = "Every human player was offline for ${game.offlinePauseElapsed}; the limit is $limit",
            eligible = { current -> isOverdue(current) && offlinePause.allHumansOffline(current) && admission.isOpen() },
        )
    }

    /**
     * [game] 是否未結束，而且離線暫停的累計時間已達到正值的時限。
     *
     * @param game 對局。
     * @return 已達時限時為 true。
     */
    private fun isOverdue(game: Game): Boolean {
        val limit = settings.offlinePauseLimit
        return limit.isPositive() && !game.isMatchOver && game.offlinePauseElapsed >= limit
    }
}
