package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.environment.MinecraftEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldStopTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarkerChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWorldOpenings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestFreezeNotices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestObservationPauses
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.DecisionTimeoutHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.DecisionTimerHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.EntitySpawnRefusals
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.HumanCommandObservers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.InitialDealProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.MatchSeedSources
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.RemovedMatchClearListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.ReturnToRoomHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TableEndListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHolds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationSettlementListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinCelebrationRequestAdjusters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.DevelopmentWorldHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.DevelopmentWorldPreparation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.MahjongCraftDevelopmentEntrypoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.world.provide
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerStopRunner.StopStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestMatchSeeds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestPacketGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestStartupFaultRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestUpgradeRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldAssembly
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.get
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinRoundContinuationState
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinShowcaseOverride
import org.koin.core.Koin
import org.koin.core.module.Module

/**
 * debug 模組接上本體的進入點。
 *
 * - 程序初始化：載入 debug 服務，登記 `/mahjongcraft debug` 指令樹，伺服器停止時丟掉自動測試在它上面扣住封包的收送方式，登記自動測試的刻速擁有者。開發執行帶自動測試設定時，掛上專用伺服器的自動測試；
 *   帶啟動故障測試設定時，掛上啟動失敗的故障注入；帶升級測試設定時，掛上跨 Minecraft 版本開啟地圖的升級測試。
 * - 每次開啟存檔的第一段：建立這次存檔的胡牌後續模式狀態，以它登記可切換胡牌後本局繼續流程的解析器，並提供給這次存檔的容器；
 *   伺服器自動測試的存檔另外提供不限時的停止時限。
 * - 第二段：建立並附加 [DebugWorldServices]，接上和牌展示調整與牌桌結束通知，登記 debug 的
 *   tick 工作與壓力測試的補償，並讓自動測試登記它在存檔中的監聽器。
 */
class DebugDevelopmentEntrypoint : MahjongCraftDevelopmentEntrypoint {
    /** 專用伺服器的自動測試。這次執行不做伺服器自動測試時為 null。 */
    private var serverAutotest: AutotestServerRunner? = null

    /** 啟動故障測試。這次執行不做時為 null。 */
    private var startupFault: AutotestStartupFaultRunner? = null

    /** 跨 Minecraft 版本開啟地圖的升級測試。這次執行不做時為 null。 */
    private var upgrade: AutotestUpgradeRunner? = null

    override fun koinModules(): List<Module> = listOf(debugServerModule)

    override fun initialize(koin: Koin, events: ServerEvents) {
        // 頻道必須在模組初始化時宣告，客戶端的接收器才能在加入伺服器之前登記。
        AutotestMarkerChannel.channel
        AutotestFreezeNotices.channel
        koin.get<DebugCommand>().register(events)
        events.onServerStopped(AutotestPacketGate::discardOwnedBy)
        AutotestTickRateOwners.register(events)
        AutotestObservationPauses.register(events)
        // 伺服器自動測試只在 autotestServer 任務啟動、指定了階段的伺服器上執行，其他伺服器照常啟動。
        if (AutotestSelection.current != null && AutotestServerRunner.requestedPhase() != null) {
            serverAutotest = AutotestServerRunner(koin).also { it.register(events) }
        }
        // 啟動故障測試只在 autotestServerStartupFault 任務啟動的伺服器上執行。
        if (AutotestStartupFaultRunner.requested()) startupFault = AutotestStartupFaultRunner(koin.get()).also { it.register(events) }
        // 升級測試只在 autotestUpgradeCreate 與 autotestUpgradeCheck 任務啟動的伺服器上執行。
        AutotestUpgradeRunner.requestedPhase()?.let { phase -> upgrade = AutotestUpgradeRunner(koin, phase).also { it.register(events) } }
    }

    override fun prepareWorld(preparation: DevelopmentWorldPreparation): DevelopmentWorldHook {
        val continuationState = DebugWinRoundContinuationState()
        preparation.provide(continuationState)
        // 伺服器自動測試的存檔停止時不設上限：關服的檢查與機器速度無關，各段逾時的處理由以受控時間驅動的測試檢查。
        if (serverAutotest != null) preparation.provide(WorldStopTimings.UNLIMITED)
        DebugMahjongExtension.DEBUG_RULE_MODULE_IDS.forEach { ruleModuleId ->
            preparation.addWinRoundContinuation(DebugWinRoundContinuationResolver(ruleModuleId = ruleModuleId, state = continuationState))
        }
        return DevelopmentWorldHook { runtime, assembly -> initializeWorld(runtime, assembly, continuationState) }
    }

    /**
     * 第二段組裝：附加這次存檔的 debug 服務並登記它們的世界事件與回呼。
     *
     * @param runtime 正在組裝的存檔執行環境。
     * @param assembly 這次存檔的受限取得入口。
     * @param continuationState 第一段建立、解析器使用的同一份胡牌後續模式狀態。
     */
    private fun initializeWorld(runtime: WorldRuntime, assembly: WorldAssembly, continuationState: DebugWinRoundContinuationState) {
        val debug = assembly.get<DebugWorldServices>()
        val showcaseOverride = assembly.get<DebugWinShowcaseOverride>()
        val probe = debug.winPresentationProbe
        // 調整器依登記順序執行：先記錄呼叫，再套用展示覆寫，最後才是注入的失敗。
        assembly.get<WinCelebrationRequestAdjusters>().apply {
            register(probe::recordAdjustment)
            register(showcaseOverride::applyTo)
            register(probe::failAdjustmentIfArmed)
        }
        assembly.get<WinPresentationProbes>().apply {
            register(probe)
            register(debug.drawAttempts)
        }
        assembly.get<DecisionTimerHolds>().register(debug.decisionTimerHold)
        assembly.get<DecisionTimeoutHolds>().register(debug.decisionTimeoutHold)
        assembly.get<InitialDealProbes>().register(debug.dealOccupant)
        assembly.get<MatchSeedSources>().register(AutotestMatchSeeds { room -> debug.moduleRegistry.getModule(room.gameConfig.ruleConfig) })
        assembly.get<ReturnToRoomHolds>().register(debug.returnGate)
        assembly.get<HumanCommandObservers>().register(debug.humanCommands)
        assembly.get<RemovedMatchClearListeners>().register(debug.removedMatchClears)
        assembly.get<TablePresentationSettlementListeners>().register(probe)
        assembly.get<TablePresentationHolds>().register(debug.presentationGate)
        assembly.get<EntitySpawnRefusals>().register(debug.spawnFault)
        assembly.get<TableEndListeners>().register { tableId ->
            continuationState.clear(tableId)
            showcaseOverride.clear(tableId)
            probe.disarm(tableId)
            debug.drawAttempts.clear(tableId)
        }
        runtime.attach(DebugWorldServices.KEY, debug)
        runtime.resources.registerCompensation("abandon stress test") { debug.stressController.abandon() }
        // tick 結束時先清除到期的臨時 entity，再推進壓力測試，再記錄自動測試觀察的牌桌，最後處理結果標記。
        if (assembly.get<MinecraftEnvironment>().isDevelopment) {
            debug.entityLifecycle.registerTicking(runtime.events)
            debug.stressController.registerTicking(runtime.events)
            debug.tableTickRecorder.registerTicking(runtime.events)
            // 結果標記排在正式的結果交付之後處理：正式的每刻處理在這次存檔組裝時先登記。
            debug.resultMarkers.registerTicking(runtime.events)
            assembly.registerStopSteps(
                steps = listOf(
                    StopStep("stop the stress test", debug.stressController::stopForShutdown),
                    StopStep("fail pending result markers") { debug.resultMarkers.stop() },
                ),
                finalSteps = listOf(StopStep("close the stress test environment", debug.stressController::closeEnvironment)),
            )
        }
        serverAutotest?.attachWorld(runtime, assembly)
        startupFault?.attachWorld(runtime)
        upgrade?.attachWorld(runtime, debug.historyGeneration)
        AutotestWorldOpenings.opened(runtime)
    }
}
