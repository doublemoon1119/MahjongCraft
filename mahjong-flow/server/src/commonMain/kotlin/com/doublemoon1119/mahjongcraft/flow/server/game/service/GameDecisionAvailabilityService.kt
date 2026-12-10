package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.state.requireNoHeldVenueWrite
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * 同一個場地的計時交接與之後的同步在同一把場地鎖內依序完成：上一次交接的結果（例如暫停時的隱藏）送出之前，下一次交接
 * （例如恢復）不會開始。場地鎖只在有人使用時存在，最後一位使用者離開時移除。
 *
 * @property busyGate 查詢目前是否有阻擋遊戲流程的呈現。
 * @property timerManager 管理 runtime timer 及其中斷狀態。
 * @property synchronizer 計時交接之後立即同步場地的決策提示與倒數。
 * @property offlinePause 判斷所有真人是否都離線。null 時不因離線暫停，例如沒有連線概念的離線牌譜產生。
 */
class GameDecisionAvailabilityService(
    private val busyGate: GamePresentationBusyGate,
    private val timerManager: GameDecisionTimerManager,
    private val synchronizer: ObserverVenueSynchronizer,
    private val offlinePause: OfflineMatchPause? = null,
) {
    /** 保護場地鎖索引。 */
    private val venueLocksMutex = Mutex()

    /** 以場地索引、正在使用的交接與同步鎖。 */
    internal val venueLocks = mutableMapOf<Uuid, VenueLock>()

    /**
     * 依目前呈現狀態調整指定遊戲的決策 availability，並在返回前同步這個場地的決策提示與倒數。
     *
     * @param gameId 欲調整的遊戲識別碼。
     * @return 呈現目前是否閒置，可否繼續接受或自動推進遊戲操作。
     */
    suspend fun reconcile(gameId: Uuid): Boolean = withVenueLock(gameId) {
        val isOffline = offlinePause?.update(gameId) == true
        val isAvailable = !busyGate.isBusy(gameId) && !isOffline
        if (isAvailable) timerManager.reconcile(gameId) else timerManager.pause(gameId)
        synchronizer.synchronize(gameId, correctDecision = false)
        isAvailable
    }

    /**
     * 在 [matchId] 這一場已從權威狀態移除之後（例如中止），丟棄它的決策計時並同步這個場地的決策提示與倒數。不讀寫場地目前的對局，
     * 場地已開始另一場時也不影響那一場的計時。
     *
     * @param gameId 場地。
     * @param matchId 已移除的場次。
     */
    suspend fun retireRemovedMatch(gameId: Uuid, matchId: Uuid) = withVenueLock(gameId) {
        timerManager.discardMatch(gameId, matchId)
        synchronizer.synchronize(gameId, correctDecision = false)
    }

    /**
     * 持有場地的交接與同步鎖執行 [block]。等待與持有鎖的期間都算使用者；最後一位使用者離開時移除這把鎖。
     *
     * @param gameId 場地。
     * @param block 持有鎖時執行的動作。
     * @return [block] 的結果。
     */
    private suspend fun <T> withVenueLock(gameId: Uuid, block: suspend () -> T): T {
        requireNoHeldVenueWrite()
        val lock = venueLocksMutex.withLock { venueLocks.getOrPut(gameId) { VenueLock() }.also { it.users++ } }
        try {
            return lock.mutex.withLock { block() }
        } finally {
            withContext(NonCancellable) {
                venueLocksMutex.withLock { if (--lock.users == 0) venueLocks.remove(gameId) }
            }
        }
    }

    /**
     * 一個場地的交接與同步鎖。
     *
     * @property mutex 鎖本身。
     * @property users 等待或持有這把鎖的呼叫數。只在持有 [venueLocksMutex] 時存取。
     */
    internal class VenueLock(val mutex: Mutex = Mutex(), var users: Int = 0)
}
