package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimeoutHold
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerHold
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.TimedOutPlayerDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueUnavailableHeldException
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import kotlin.uuid.Uuid

/**
 * 將權威決策計時器的完整逾時轉成強制自動操作。
 *
 * @property timerManager 原子取得並標記尚未處理的逾時決策。
 * @property advanceManager 為受影響的對局排程推進，由推進代打已進入強制自動操作的玩家並接續既有 AI 流程。
 * @property busyGate 認領交易內最後一次確認呈現沒有在播放，以交易讀到的場次判斷。
 * @property offlinePause 認領交易內最後一次確認對局沒有因所有真人離線而暫停。null 時不因離線而不認領。
 * @property gameplayAdmission 認領交易內最後一次確認准許遊戲推進。不准許時不認領，逾時的決策留到之後認領。
 * @property timerHold 認領交易內最後一次確認場地的決策計時沒有停住，見 [DecisionTimerHold]。停住時不認領。
 * @property timeoutHold 認領交易內最後一次確認場地的逾時沒有被擋住，見 [DecisionTimeoutHold]。擋住時不認領，逾時的決策留到之後認領。
 */
class GameDecisionTimeoutService(
    private val timerManager: GameDecisionTimerManager,
    private val advanceManager: AutomatedAdvanceManager,
    private val busyGate: GamePresentationBusyGate,
    private val offlinePause: OfflineMatchPause? = null,
    private val gameplayAdmission: GameplayAdmission,
    private val timerHold: DecisionTimerHold = DecisionTimerHold.NONE,
    private val timeoutHold: DecisionTimeoutHold = DecisionTimeoutHold.NONE,
) {
    /**
     * 處理目前所有已完整逾時的決策：認領逾時並為受影響的對局請求推進，不等待推進完成。
     *
     * 每一場的認領一被採用就請求推進；之後的場次失敗而丟出例外時，已採用的場次也已請求推進。
     *
     * @return 本次已請求推進的對局 Uuid 集合。呼叫端可據此略過同一輪對這些對局的重複請求。
     */
    suspend fun processExpiredDecisions(): Set<Uuid> {
        val timedOutDecisions = timerManager.venueIds().flatMap { gameId -> claim(gameId) }
        return timedOutDecisions.map(TimedOutPlayerDecision::gameId).toSet()
    }

    /**
     * 處理 [gameId] 目前已完整逾時的決策：認領逾時並請求推進這一局，不等待推進完成。
     *
     * @param gameId 場地。
     * @return 已認領並請求推進時為 true。
     */
    suspend fun processExpiredDecisions(gameId: Uuid): Boolean = claim(gameId).isNotEmpty()

    /**
     * 認領 [gameId] 已逾時的決策：認領交易內最後一次確認場地可用，被採用時請求推進認領的那一場；場地之後換成另一場時不推進那一場。
     * 認領因場地不可用被拒時這個場地這次不認領，不影響其他場地。
     *
     * @param gameId 場地。
     * @return 交出的認領。
     */
    private suspend fun claim(gameId: Uuid): List<TimedOutPlayerDecision> = try {
        timerManager.claimTimedOutDecisions(
            gameId = gameId,
            canClaim = ::isAvailable,
            onClaimed = { claimedGameId, claimed -> advanceManager.request(claimedGameId, claimed.first().matchId) },
        )
    } catch (_: VenueUnavailableHeldException) {
        emptyList()
    }

    /**
     * 交易讀到的對局目前是否可以認領逾時：准許遊戲推進、呈現沒有在播放、計時沒有停住、逾時沒有被擋住，也沒有因所有真人離線而暫停。只讀已發布的狀態
     * 與准許狀態，不查詢世界。
     *
     * @param game 交易讀到的對局。
     * @return 可以認領時為 true。
     */
    private fun isAvailable(game: Game): Boolean = gameplayAdmission.isOpen() &&
        !busyGate.isBusyFor(game.id, game.matchId) &&
        !timerHold.holds(game.id) &&
        !timeoutHold.holds(game.id) &&
        offlinePause?.isPaused(game) != true
}
