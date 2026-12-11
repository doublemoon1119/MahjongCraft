package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimeoutService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.OfflinePauseExpiryService
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/**
 * 以 Minecraft server tick 驅動權威決策逾時、自動操作心跳與時間同步的 adapter。
 *
 * 每張桌的處理：
 *
 * - 經由 [GameAdvanceRotation] 分散到一秒內的各個 tick，每張桌每秒一次，在它自己的工作中進行（見 [DecisionTickProcessor]）。
 *   一張桌卡住（例如等待場地寫入）時，其他桌照常處理。
 * - 每張桌的工作依序：
 *   1. 依呈現與真人在線狀態暫停或恢復計時，之後同步決策提示與倒數。
 *   2. 所有真人離線太久時中止對局；超過時限時這一輪到此為止，不認領逾時。
 *   3. 認領這張桌已逾時的決策並請求推進，再同步決策提示。
 *   4. 沒有逾時、呈現閒置而且沒有在推進時，請求推進一次。推進本身由 [AutomatedAdvanceManager] 在各局自己的協程中進行，
 *      這裡只請求、不等待。
 *
 * 每秒一次的全域處理在它自己的工作中進行：丟掉對局已不存在的場地的計時紀錄，再以伺服器時間校正所有倒數。
 *
 * 每張桌的工作與全域處理中可以隔離的失敗記錄後等下一輪重試；取消照常往外傳。
 *
 * @param appScope 將工作綁定目前 server session。
 * @param dispatchers 確保計時工作在 server thread 執行。
 * @property failurePolicy 判斷失敗能否記錄後等下一輪重試。無法隔離的失敗原樣往外傳。
 * @property availabilityService 依呈現與真人在線狀態暫停或恢復決策計時。
 * @property timeoutService 認領逾時並請求推進。
 * @param timerManager 丟掉對局已不存在的場地的計時紀錄。
 * @property offlinePauseExpiryService 中止所有真人都離線、暫停超過伺服器設定時限的對局。
 * @param store 依已發布的權威狀態列出進行中的對局，不取 store 的鎖。
 * @property advanceManager 請求推進各對局的自動操作，並查詢對局是否已在推進。
 * @property synchronizer 同步決策提示，並每秒以伺服器時間校正一次所有真人決策者的倒數。
 * @property busyGate 判斷對局是否仍在播放呈現。播放中的對局這一輪不請求推進。
 */
class DecisionTimerScheduler(
    appScope: AppCoroutineScope,
    dispatchers: CoroutineDispatchers,
    private val failurePolicy: ExtensionFailurePolicy,
    private val availabilityService: GameDecisionAvailabilityService,
    private val timeoutService: GameDecisionTimeoutService,
    timerManager: GameDecisionTimerManager,
    private val offlinePauseExpiryService: OfflinePauseExpiryService,
    store: AuthoritativeStateStore,
    private val advanceManager: AutomatedAdvanceManager,
    private val synchronizer: ObserverVenueSynchronizer,
    private val busyGate: GamePresentationBusyGate,
) {
    /** 決策逾時處理錯誤的專用 logger。 */
    private val logger = mahjongCraftLogger(DecisionTimerScheduler::class)

    /** 協調每個 tick 啟動的工作。 */
    private val processor = DecisionTickProcessor(
        rotation = GameAdvanceRotation(TICKS_PER_SECOND),
        launch = { block -> appScope.launch(dispatchers.main) { block() } },
        listGames = { store.published.value.snapshot.games.keys },
        processTable = { gameId -> isolating("Failed to process decision timers of game $gameId") { processTable(gameId) } },
        globalWork = {
            isolating("Failed to synchronize decision timers") {
                timerManager.forgetRemovedVenues()
                synchronizer.correctAll()
            }
        },
    )

    /**
     * 登記每 tick 的處理。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onServerTickEnd { tick() }
    }

    /** 執行一個 server tick 的處理，見 [DecisionTickProcessor.tick]。只在伺服器執行緒上呼叫。 */
    internal fun tick() = processor.tick()

    /**
     * 一張桌一輪的處理，步驟見類別說明。
     *
     * @param gameId 對局。
     */
    private suspend fun processTable(gameId: Uuid) {
        availabilityService.reconcile(gameId)
        if (offlinePauseExpiryService.abortExpired(gameId)) return
        if (timeoutService.processExpiredDecisions(gameId)) {
            synchronizer.synchronize(gameId, correctDecision = false)
            return
        }
        // 每一輪都巡一次，不是只處理剛好逾時的對局：玩家一旦被標記成強制自動操作，或整桌都是 AI，就不會再產生任何逾時事件，
        // 這種桌子只能靠巡邏推進。桌子本來就沒事要做時，推進很快就會結束。
        if (!busyGate.isBusy(gameId) && !advanceManager.isAdvancing(gameId)) advanceManager.request(gameId)
    }

    /**
     * 執行 [block]，可以隔離的失敗記錄後讓下一輪重試；取消與無法隔離的失敗照常往外傳。
     *
     * @param message 記錄失敗時的訊息。
     * @param block 要執行的處理。
     */
    private suspend fun isolating(message: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (cancellation: CancellationException) {
            // 關服或 session 結束時的取消照常往外傳，不記成錯誤。
            throw cancellation
        } catch (throwable: Throwable) {
            // 這裡是逾時與巡邏請求推進的入口：沒有真人送出封包時，就靠這個 tick 迴圈請求推進對局。
            // 可以隔離的失敗記錄後讓下一輪重試，避免停擺；記憶體不足等嚴重錯誤照常往外傳。
            if (!failurePolicy.isIsolatable(throwable)) throw throwable
            logger.error(message, throwable)
        }
    }

    private companion object {
        /** Minecraft 正常運行時每秒的 server tick 數。每張桌每秒處理一次，全域處理每秒一次。 */
        const val TICKS_PER_SECOND = 20
    }
}
