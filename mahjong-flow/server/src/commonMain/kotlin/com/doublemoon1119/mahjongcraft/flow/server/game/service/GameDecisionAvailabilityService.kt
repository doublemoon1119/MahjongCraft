package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueLocks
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
 * 同一個場地的計時交接在同一把場地鎖內依序完成；場地鎖只在有人使用時存在，最後一位使用者離開時移除（見 [VenueLocks]）。
 * 交接之後的同步在放開場地鎖之後才執行：同步送出的是同步當下已發布的最新狀態，所以多次交接的同步即使交錯，最後送出的仍是
 * 最新的狀態；同步卡住時也不會擋住同一個場地之後的交接。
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
    /** 每個場地的交接與同步鎖。 */
    internal val venueLocks = VenueLocks()

    /**
     * 依場地目前能否接受命令調整指定遊戲的決策可用狀態，並在返回前同步這個場地的決策提示與倒數。
     *
     * @param gameId 欲調整的遊戲識別碼。
     * @return 場地目前能否接受或自動推進遊戲操作：沒有忙碌中的工作、也沒有因離線暫停時為 true。計時停住（見 [DecisionTimerHold]）
     *   不影響這個結果。
     */
    suspend fun reconcile(gameId: Uuid): Boolean {
        val isAvailable = withVenueLock(gameId) {
            val isOffline = offlinePause?.update(gameId) == true
            val isAvailable = !busyGate.isBusy(gameId) && !isOffline
            if (isAvailable && !timerHold.holds(gameId)) {
                // 排隊等待寫入期間呈現可能已開始或計時被停住，交易內再確認一次；交易內看到呈現忙碌時場地也不可用。
                var busyInside = false
                timerManager.reconcile(
                    gameId = gameId,
                    paused = { game ->
                        busyInside = busyGate.isBusyFor(game.id, game.matchId)
                        busyInside || timerHold.holds(game.id)
                    },
                )
                !busyInside
            } else {
                timerManager.pause(gameId)
                isAvailable
            }
        }
        synchronizer.synchronize(gameId, correctDecision = false)
        return isAvailable
    }

    /**
     * 不論場地目前是否可用，暫停指定遊戲的決策計時並寫回剩餘時間，返回前同步這個場地的決策提示與倒數，例如平台確認牌桌不見或
     * 搬動之後。之後的 [reconcile] 依當時的狀態決定是否恢復。
     *
     * @param gameId 欲暫停的遊戲識別碼。
     */
    suspend fun pause(gameId: Uuid) {
        withVenueLock(gameId) { timerManager.pause(gameId) }
        synchronizer.synchronize(gameId, correctDecision = false)
    }

    /**
     * 持有場地的交接與同步鎖執行 [block]，見 [VenueLocks.withLock]。
     *
     * @param gameId 場地。
     * @param block 持有鎖時執行的動作。
     * @return [block] 的結果。
     */
    private suspend fun <T> withVenueLock(gameId: Uuid, block: suspend () -> T): T = venueLocks.withLock(gameId, block)
}
