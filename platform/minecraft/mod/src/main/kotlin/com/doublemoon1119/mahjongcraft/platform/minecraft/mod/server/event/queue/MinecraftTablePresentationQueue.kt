package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.ServerLoopTickScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.TickMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldSimulationTicks
import net.minecraft.server.MinecraftServer

/**
 * 一個存檔的呈現佇列，擷取 Minecraft 伺服器。
 *
 * - 演出的延遲以遊戲時間計算；不准許遊戲推進時（例如世界凍結）不開始新的演出。
 * - 致命退休的期限以伺服器 tick 計算，世界凍結時照樣前進。
 *
 * @param tickClock 存檔的遊戲時間。
 * @param serverLoopTicks 伺服器維護工作的延遲排程。
 * @param simulationTicks 世界模擬的 tick。
 * @param sessionState 處置與致命錯誤時清理的呈現狀態。
 */
class MinecraftTablePresentationQueue(
    tickClock: TickMonotonicClock,
    serverLoopTicks: ServerLoopTickScheduler,
    simulationTicks: WorldSimulationTicks,
    sessionState: TablePresentationSessionState<MinecraftPresentationServerThread>,
) : TablePresentationQueue<MinecraftPresentationServerThread>(
    tickScheduler = PresentationTickScheduler(tickClock::scheduleAfter),
    sessionState = sessionState,
    watchdogScheduler = PresentationTickScheduler(serverLoopTicks::scheduleAfter),
    startAdmitted = simulationTicks::isOpen,
) {
    /**
     * 為啟動完成的伺服器開始 session。
     *
     * @param server 擷取的伺服器。
     */
    fun startSession(server: MinecraftServer) {
        startSession(MinecraftPresentationServerThread(server))
    }

    /**
     * tick 結束時的備援抽取，只處理擷取的伺服器。
     *
     * @param server 觸發事件的伺服器。
     */
    fun onTickEnd(server: MinecraftServer) {
        onTickEnd { captured -> captured.server === server }
    }
}
