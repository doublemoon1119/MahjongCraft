package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.TickMonotonicClock
import net.minecraft.server.MinecraftServer

/**
 * 一個存檔的呈現佇列，擷取 Minecraft 伺服器，延遲以存檔的 tick 時鐘計算。
 *
 * @param tickClock 存檔的 tick 時鐘。
 * @param sessionState 處置與致命錯誤時清理的呈現狀態。
 */
class MinecraftTablePresentationQueue(
    tickClock: TickMonotonicClock,
    sessionState: TablePresentationSessionState<MinecraftPresentationServerThread>,
) : TablePresentationQueue<MinecraftPresentationServerThread>(
    tickScheduler = PresentationTickScheduler(tickClock::scheduleAfter),
    sessionState = sessionState,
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
