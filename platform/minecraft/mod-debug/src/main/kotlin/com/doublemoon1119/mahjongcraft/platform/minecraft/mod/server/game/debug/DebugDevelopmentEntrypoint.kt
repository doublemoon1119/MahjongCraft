@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestSelection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWorldOpenings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.MahjongCraftDevelopmentEntrypoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TableEndListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinCelebrationRequestAdjusters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestStartupFaultRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinRoundContinuationState
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.presentation.DebugWinShowcaseOverride
import org.koin.core.Koin
import org.koin.core.module.Module

/**
 * debug 模組接上本體的進入點。
 *
 * - 載入 debug 服務，接上和牌展示調整與牌桌結束通知。
 * - 登記 `/mahjongcraft debug` 指令。
 * - 開發執行帶自動測試設定時，掛上專用伺服器的自動測試；帶啟動故障測試設定時，掛上啟動失敗的故障注入。
 * - 每次開啟存檔時附加 [DebugWorldServices]，在存檔登記 debug 的 tick 工作，並讓自動測試登記它在存檔中的監聽器。
 */
class DebugDevelopmentEntrypoint : MahjongCraftDevelopmentEntrypoint {
    /** 專用伺服器的自動測試。這次執行不做伺服器自動測試時為 null。 */
    private var serverAutotest: AutotestServerRunner? = null

    override fun koinModules(): List<Module> = listOf(debugServerModule)

    override fun initialize(koin: Koin, events: ServerEvents) {
        val showcaseOverride = koin.get<DebugWinShowcaseOverride>()
        val continuationState = koin.get<DebugWinRoundContinuationState>()
        koin.get<WinCelebrationRequestAdjusters>().register(showcaseOverride::applyTo)
        koin.get<TableEndListeners>().register { tableId ->
            continuationState.clear(tableId)
            showcaseOverride.clear(tableId)
        }
        koin.get<DebugCommand>().register(events)
        // 伺服器自動測試只在 autotestServer 任務啟動、指定了階段的伺服器上執行，其他伺服器照常啟動。
        if (AutotestSelection.current != null && AutotestServerRunner.requestedPhase() != null) {
            serverAutotest = AutotestServerRunner(koin).also { it.register(events) }
        }
        // 啟動故障測試只在 autotestServerStartupFault 任務啟動的伺服器上執行。
        if (AutotestStartupFaultRunner.requested()) AutotestStartupFaultRunner(koin.get()).register(events)
    }

    override fun initializeWorld(runtime: WorldRuntime, koin: Koin) {
        val debug = koin.get<DebugWorldServices>()
        runtime.attach(DebugWorldServices.KEY, debug)
        debug.debugCommand.registerTicking(runtime.events)
        serverAutotest?.attachWorld(runtime)
        AutotestWorldOpenings.opened(runtime)
    }
}
