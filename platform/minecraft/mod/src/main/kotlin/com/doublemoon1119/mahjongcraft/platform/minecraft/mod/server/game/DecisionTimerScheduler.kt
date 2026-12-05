package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimeoutService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.OfflinePauseExpiryService
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 以 Minecraft server tick 驅動權威決策逾時、自動操作心跳與時間同步的 adapter。
 *
 * 每局的推進：
 *
 * - 經由 [GameAdvanceRotation] 分散到一秒內的各個 tick。每局每秒請求推進一次，不同對局在不同 tick 請求，避免擠在同一個 tick。
 * - 推進本身由 [AutomatedAdvanceManager] 在各局自己的協程中進行。這裡只請求、不等待，AI 決策期間其他對局與全域處理照常進行。
 * - 請求推進前只檢查呈現是否忙碌與是否已在推進，不另外重新計時或同步倒數，因此每局每秒的權威狀態更新與倒數封包次數不變。
 *
 * 每秒一次的全域處理：
 *
 * 1. 暫停所有 busy 桌並重新計時，每局各自同步有改變的決策提示與倒數。
 * 2. 丟掉對局已不存在的場地的計時紀錄，中止所有真人離線過久的對局，再判定逾時，並同步逾時的對局。逾時已請求推進的對局不在同一輪
 *    重複請求。
 * 3. 以伺服器時間校正所有倒數。每個倒數只在這一步校正一次。
 *
 * 每個 tick 的處理見 [DecisionTickProcessor]。
 *
 * @property appScope 將工作綁定目前 server session。
 * @property dispatchers 確保計時工作在 server thread 執行。
 * @property failurePolicy 判斷每 tick 處理中丟出的失敗能否記錄後等下個 tick 重試。無法隔離的失敗原樣往外傳。
 * @param availabilityService 在逾時判定前先暫停 busy 桌，並在閒置後恢復決策。
 * @param timeoutService 執行與平台無關的逾時政策。
 * @param timerManager 丟掉對局已不存在的場地的計時紀錄。
 * @param offlinePauseExpiryService 中止所有真人都離線、暫停超過伺服器設定時限的對局。
 * @param gameRepository 用於列出所有進行中對局，供心跳巡邏使用。
 * @param advanceManager 請求推進各對局的自動操作，並查詢對局是否已在推進。
 * @param synchronizer 同步決策提示，並每秒以伺服器時間校正一次所有真人決策者的倒數。
 * @param busyGate 判斷對局是否仍在播放呈現。播放中的對局這一輪不推進。
 */
class DecisionTimerScheduler(
    private val appScope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
    private val failurePolicy: ExtensionFailurePolicy,
    availabilityService: GameDecisionAvailabilityService,
    timeoutService: GameDecisionTimeoutService,
    timerManager: GameDecisionTimerManager,
    offlinePauseExpiryService: OfflinePauseExpiryService,
    gameRepository: GameRepository,
    advanceManager: AutomatedAdvanceManager,
    synchronizer: ObserverVenueSynchronizer,
    busyGate: GamePresentationBusyGate,
) {
    /** 決策逾時處理錯誤的專用 logger。 */
    private val logger = mahjongCraftLogger(DecisionTimerScheduler::class)

    /** 協調每個 tick 的推進與每秒一次的全域處理。 */
    private val processor = DecisionTickProcessor(
        rotation = GameAdvanceRotation(TICKS_PER_SECOND),
        listGames = { gameRepository.getAllGameIds() },
        reconcile = { gameId -> availabilityService.reconcile(gameId) },
        settleTimeouts = {
            timerManager.forgetRemovedVenues()
            offlinePauseExpiryService.abortExpired()
            timeoutService.processExpiredDecisions()
        },
        synchronize = { gameId -> synchronizer.synchronize(gameId, correctDecision = false) },
        isBusy = busyGate::isBusy,
        isAdvancing = advanceManager::isAdvancing,
        requestAdvance = advanceManager::request,
        correctAll = { synchronizer.correctAll() },
    )

    /** 避免上一輪尚未完成時重複啟動處理。處理中的 tick 只標記待推進。 */
    private var isProcessing = false

    /**
     * 登記每 tick 的推進與每秒一次的決策計時處理。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onServerTickEnd {
            processor.advanceTick()
            if (isProcessing) return@onServerTickEnd
            isProcessing = true
            appScope.launch(dispatchers.main) {
                try {
                    processor.process()
                } catch (cancellation: CancellationException) {
                    // 關服或 session 結束時的取消照常往外傳，不記成錯誤。
                    throw cancellation
                } catch (throwable: Throwable) {
                    // 這裡是逾時與巡邏請求推進的入口：沒有真人送出封包時，就靠這個 tick 迴圈請求推進對局。
                    // 可以隔離的失敗記錄後讓下個 tick 重試，避免全域處理停擺；記憶體不足等嚴重錯誤照常往外傳。
                    if (!failurePolicy.isIsolatable(throwable)) throw throwable
                    logger.error("Failed to process expired decisions or synchronize timers", throwable)
                } finally {
                    isProcessing = false
                }
            }
        }
    }

    private companion object {
        /** Minecraft 正常運行時每秒的 server tick 數。每局每秒推進一次，全域處理每秒一次。 */
        const val TICKS_PER_SECOND = 20
    }
}
