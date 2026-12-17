package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.serverFreezeReachesClients
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.serverFrozen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.setServerFrozen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import net.minecraft.server.MinecraftServer
import java.util.Collections
import java.util.WeakHashMap

/**
 * 自動測試的觀察暫停：在要觀察的那一刻停住世界模擬，讓用戶端看到、截圖之後再放行。
 *
 * - 以世界凍結停住（見 [serverFrozen]）：世界時間、實體與牌局推進都停，伺服器主執行緒的工作與網路照常。有原版凍結的版本用原版的，
 *   沒有的版本用除錯模組加上的凍結並以 [AutotestFreezeNotices] 通知用戶端。
 * - 暫停可以當場開始（[hold]），也可以登記一個條件，在條件成立的那一刻結束時開始（[holdWhen]，例如 [holdAt] 的主世界遊戲時間）：
 *   刻結束時世界已經跑完這一刻，實體在這一刻的變化也已排在凍結通知之前送出。
 * - 自己發出的凍結與解除不讓刻速租約失效（見 [isOwnChange]）；租約期間別人的凍結照樣是干擾。
 * - 世界已經凍結（例如玩家下了凍結指令）時不開始；放行時世界已不是凍結時不解除。
 * - 只在整合伺服器使用；所有方法都在伺服器主執行緒呼叫，[isOwnChange] 除外（見它的說明）。
 * - 伺服器停止時登記的暫停以「沒有開始」結束並清掉狀態。
 */
object AutotestObservationPauses {
    /** 伺服器實例對應的狀態。 */
    private val entries: MutableMap<MinecraftServer, ObservationPause> = Collections.synchronizedMap(WeakHashMap())

    /**
     * 登記刻結束與停止的處理。程序初始化時呼叫一次。
     *
     * @param events 伺服器事件。
     */
    fun register(events: ServerEvents) {
        events.onServerTickEnd { server -> entries[server]?.onTickEnd() }
        events.onServerStopping { server -> entries.remove(server)?.cancel() }
    }

    /**
     * 凍結的改變是不是這裡發出的。版本轉接的 mixin 在凍結改變的開頭呼叫，在發出改變的同一個呼叫裡，所以讀到的就是這一次。
     *
     * @param server 伺服器。
     * @return 是這裡發出的時為 true。
     */
    @JvmStatic
    fun isOwnChange(server: MinecraftServer): Boolean = entries[server]?.changing == true

    /**
     * 這個伺服器能不能暫停。
     *
     * @param server 伺服器。
     * @return 是整合伺服器、版本有凍結時為 true。
     */
    fun available(server: MinecraftServer): Boolean = !server.isDedicatedServer && serverFrozen(server) != null

    /**
     * 當場開始暫停。
     *
     * @param server 整合伺服器。
     * @return 開始時為 true；不能暫停、世界已經凍結或已在暫停中時為 false。
     */
    fun hold(server: MinecraftServer): Boolean = available(server) && pause(server).hold()

    /**
     * 結束這裡開始的暫停。沒有在暫停時不做事。
     *
     * @param server 整合伺服器。
     * @return 解除了凍結時為 true；沒有在暫停，或世界已被別人解除凍結時為 false。
     */
    fun release(server: MinecraftServer): Boolean = entries[server]?.release() == true

    /** @return 這裡是否正在暫停 [server]。 */
    fun holding(server: MinecraftServer): Boolean = entries[server]?.holding == true

    /** @return [server] 是否有登記中的暫停條件。 */
    fun pending(server: MinecraftServer): Boolean = entries[server]?.pending == true

    /**
     * 登記在主世界遊戲時間到達 [gameTime] 的那一刻結束時開始暫停，見 [holdWhen]。
     *
     * @param server 整合伺服器。
     * @param gameTime 主世界遊戲時間。
     * @return 暫停開始時以 true 完成；不能開始、被取代或伺服器停止時以 false 完成。
     */
    fun holdAt(server: MinecraftServer, gameTime: Long): Deferred<Boolean> = holdWhen(server) { current -> current.overworld().gameTime >= gameTime }

    /**
     * 登記在 [condition] 成立的那一刻結束時開始暫停，取代之前登記的條件（之前的以 false 完成）。
     *
     * 每次刻結束時檢查，登記時已成立的話在下一次刻結束時開始。正在暫停時不檢查，等放行之後才檢查。
     *
     * @param server 整合伺服器。
     * @param condition 在伺服器主執行緒呼叫的條件。
     * @return 暫停開始時以 true 完成；不能開始、被取代或伺服器停止時以 false 完成；條件丟出例外時以那個例外完成。
     */
    fun holdWhen(server: MinecraftServer, condition: (MinecraftServer) -> Boolean): Deferred<Boolean> {
        if (!available(server)) return CompletableDeferred(false)
        return pause(server).holdWhen { condition(server) }
    }

    /**
     * 取消登記中的暫停條件（以 false 完成）。
     *
     * @param server 整合伺服器。
     */
    fun cancelTarget(server: MinecraftServer) {
        entries[server]?.cancel()
    }

    /**
     * [server] 的狀態，沒有時建立。
     *
     * @param server 整合伺服器。
     * @return 狀態。
     */
    private fun pause(server: MinecraftServer): ObservationPause = entries.getOrPut(server) {
        ObservationPause(
            frozen = { serverFrozen(server) },
            setFrozen = { frozen ->
                check(setServerFrozen(server, frozen)) { "This version cannot freeze the world" }
                if (!serverFreezeReachesClients()) AutotestFreezeNotices.broadcast(server, frozen)
            },
        )
    }
}
