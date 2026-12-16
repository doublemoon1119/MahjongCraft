package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.HeldAbort
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflinePauseExpiryService
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * 依平台呈現忙碌狀態與真人是否在線，統一暫停或恢復玩家決策計時，並立即同步決策提示與倒數。
 *
 * Coordinator、session restore、scheduler 與直接重建權威狀態的 debug 工具應使用本服務，不得自行拼接
 * timer manager 與同步。如此 blocking presentation 一開始就會保存剩餘時間並隱藏提示，呈現結束
 * 後才從同一筆剩餘時間恢復。
 *
 * 所有真人都離線時（見 [OfflineMatchPause]）與呈現忙碌相同地暫停：計時器停止並寫回剩餘時間，自動推進、代打與 AI 都不進行。
 * 任何一位真人重新在線後，下一次 reconcile 就從暫停前的剩餘時間繼續。
 *
 * [timerHold] 停住場地時只暫停計時，不影響回傳的可用狀態：場地照常接受操作與自動推進，只是決策不會逾時。
 *
 * 每次校正取得同桌寫入一次（見 [GameDecisionTimerManager.holdingVenue]），依序判斷離線、需要時中止離線逾時的對局、校正或暫停計時，
 * 中間不會插入同一個場地的其他寫入。第一次進入離線暫停時先暫停計時並寫回，寫回之後才記下暫停；寫回失敗或被取消時不記下，
 * 下一次校正重新判斷。同步在放開寫入之後才執行：同步送出的是同步當下
 * 已發布的最新狀態，所以多次校正的同步即使交錯，最後送出的仍是最新的狀態；同步卡住時也不會擋住同一個場地之後的校正。
 *
 * @property busyGate 查詢目前是否有阻擋遊戲流程的呈現。
 * @property timerManager 管理 runtime timer 及其中斷狀態。
 * @property synchronizer 計時交接之後立即同步場地的決策提示與倒數。
 * @property offlinePause 判斷所有真人是否都離線。null 時不因離線暫停，例如沒有連線概念的離線牌譜產生。
 * @property timerHold 判斷場地的決策計時是否停住，見 [DecisionTimerHold]。
 */
class GameDecisionAvailabilityService(
    private val busyGate: GamePresentationBusyGate,
    private val timerManager: GameDecisionTimerManager,
    private val synchronizer: ObserverVenueSynchronizer,
    private val offlinePause: OfflineMatchPause? = null,
    private val timerHold: DecisionTimerHold = DecisionTimerHold.NONE,
) {
    /**
     * 依場地目前能否接受命令調整指定遊戲的決策可用狀態，並在返回前同步這個場地的決策提示與倒數。不中止離線逾時的對局。
     *
     * @param gameId 欲調整的遊戲識別碼。
     * @return 場地目前能否接受或自動推進遊戲操作：沒有忙碌中的工作、也沒有因離線暫停時為 true。計時停住（見 [DecisionTimerHold]）
     *   不影響這個結果。
     */
    suspend fun reconcile(gameId: Uuid): Boolean = reconcileVenue(gameId, offlineExpiry = null) == AvailabilityOutcome.AVAILABLE

    /**
     * 同 [reconcile]，另外在對局離線暫停的累計時間達到時限時以 [offlineExpiry] 中止。給定期處理使用。
     *
     * 提交之後的通知失敗延到中止的收尾完成之後才丟出（見 [deferringCommitFailures]），已採用的中止一定完成收尾。
     *
     * @param gameId 欲調整的遊戲識別碼。
     * @param offlineExpiry 中止離線暫停逾時的對局。
     * @return 校正的結果。
     */
    suspend fun reconcileOrExpire(gameId: Uuid, offlineExpiry: OfflinePauseExpiryService): AvailabilityOutcome = deferringCommitFailures {
        reconcileVenue(gameId, offlineExpiry)
    }

    /**
     * [reconcile] 與 [reconcileOrExpire] 的本體。
     *
     * @param gameId 場地。
     * @param offlineExpiry 中止離線逾時的對局。null 時不中止。
     * @return 校正的結果。
     */
    private suspend fun reconcileVenue(gameId: Uuid, offlineExpiry: OfflinePauseExpiryService?): AvailabilityOutcome {
        var expiry: HeldAbort? = null
        // 呈現忙碌先在取得寫入之前查詢；之後開始的呈現由交易內的確認擋下。
        val busy = busyGate.isBusy(gameId)
        val outcome = try {
            timerManager.holdingVenue(gameId) { held ->
                // 第一次進入離線暫停時先暫停計時，寫回之後才記下暫停：暫停期間不會有仍在走的計時。
                val isOffline = offlinePause?.update(held, beforePause = { timerManager.pause(held) }) == true
                if (offlineExpiry != null && isOffline) {
                    expiry = offlineExpiry.abortHeld(held)
                    if (expiry?.adopted == true) return@holdingVenue AvailabilityOutcome.ABORTED
                }
                val isAvailable = !busy && !isOffline
                if (isAvailable && !timerHold.holds(gameId)) {
                    // 交易內再確認一次：讀到之後呈現可能已開始或計時被停住；交易內看到呈現忙碌時場地也不可用。
                    var busyInside = false
                    timerManager.reconcile(
                        held = held,
                        paused = { game ->
                            busyInside = busyGate.isBusyFor(game.id, game.matchId)
                            busyInside || timerHold.holds(game.id)
                        },
                    )
                    if (busyInside) AvailabilityOutcome.UNAVAILABLE else AvailabilityOutcome.AVAILABLE
                } else {
                    // 離線暫停時計時通常已在記下暫停之前暫停過；沒有計時器時不寫入。
                    timerManager.pause(held)
                    if (isAvailable) AvailabilityOutcome.AVAILABLE else AvailabilityOutcome.UNAVAILABLE
                }
            }
        } finally {
            // 中止的收尾在放開寫入之後進行；已判定時即使之後失敗或取消也要完成。
            expiry?.let { pending -> withContext(NonCancellable) { pending.finish() } }
        }
        synchronizer.synchronize(gameId, correctDecision = false)
        return outcome
    }

    /**
     * 不論場地目前是否可用，暫停指定遊戲的決策計時並寫回剩餘時間，返回前同步這個場地的決策提示與倒數，例如平台確認牌桌不見或
     * 搬動之後。之後的 [reconcile] 依當時的狀態決定是否恢復。
     *
     * @param gameId 欲暫停的遊戲識別碼。
     */
    suspend fun pause(gameId: Uuid) {
        timerManager.pause(gameId)
        synchronizer.synchronize(gameId, correctDecision = false)
    }

    /**
     * 交易讀到的 [game] 這一場是否仍在離線暫停：有暫停紀錄（見 [OfflineMatchPause.isPaused]），而且所有真人仍離線。
     * 可在權威交易內呼叫，在線狀態的執行緒要求見 [OfflineMatchPause.allHumansOffline]。
     *
     * 有真人重新上線時立即為 false，下一次校正（包括自動推進自己的校正）結束暫停並累加最後一段時間。
     *
     * @param game 對局。
     * @return 仍在暫停時為 true。不因離線暫停時為 false。
     */
    fun isOfflinePaused(game: Game): Boolean = offlinePause?.let { pause -> pause.isPaused(game) && pause.allHumansOffline(game) } == true
}
