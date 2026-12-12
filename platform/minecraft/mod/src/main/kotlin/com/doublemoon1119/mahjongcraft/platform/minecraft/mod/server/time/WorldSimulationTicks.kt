package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameplayAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.worldRanThisTick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.worldSimulatesThisTick
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import net.minecraft.server.MinecraftServer
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.resume

/**
 * 世界模擬的 tick 與遊戲推進的准許。
 *
 * - 每個伺服器 tick 結束時判斷一次這一刻是否有模擬世界；有模擬時依登記順序呼叫每個工作一次。
 * - 世界凍結時（例如原版 `/tick freeze`）伺服器 tick 照常結束，但不算世界模擬的 tick；單步時每一步算一個。凍結期間經過的
 *   伺服器 tick 不補算。全伺服器只判斷一次，不依維度重複計。
 * - 准許遊戲推進的期間：從一個會模擬世界的 tick 開始，到下一個 tick 開始為止，包括兩個 tick 之間伺服器處理排入工作的空檔。
 *   每個 tick 開始時、原版決定之前更新；同一個 tick 內改變凍結或單步，到下一個 tick 開始才影響准許。
 * - 等待准許的工作在准許期間的 tick 結束時恢復，不在 tick 開始的事件中執行。
 * - 只在伺服器主執行緒上更新；[isOpen] 可從任何執行緒讀取。
 *
 * @property simulatesThisTick 判斷即將開始的伺服器 tick 是否會模擬世界。
 * @property ranThisTick 判斷剛結束的伺服器 tick 是否有模擬世界。
 */
class WorldSimulationTicks(
    private val simulatesThisTick: (MinecraftServer) -> Boolean = ::worldSimulatesThisTick,
    private val ranThisTick: (MinecraftServer) -> Boolean = ::worldRanThisTick,
) : GameplayAdmission {
    /** 現在是否准許遊戲推進。還沒有 tick 開始時為 true。 */
    @Volatile
    private var open = true

    /** 每個世界模擬的 tick 依登記順序呼叫的工作。 */
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    /** 保護 [waiters] 的鎖。 */
    private val lock = Any()

    /** 等待准許的協程。 */
    private val waiters = ArrayList<CancellableContinuation<Unit>>()

    /**
     * 註冊伺服器 tick 開始與結束事件。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onServerTickStart { server -> onServerTickStart(simulatesThisTick(server)) }
        events.onServerTickEnd { server -> onServerTickEnd(ranThisTick(server)) }
    }

    /**
     * 登記每個世界模擬的 tick 結束時要做的工作。
     *
     * @param listener 工作。
     */
    fun onSimulationTick(listener: () -> Unit) {
        listeners += listener
    }

    override fun isOpen(): Boolean = open

    override suspend fun awaitOpen() {
        while (!open) {
            suspendCancellableCoroutine { continuation ->
                val registered = synchronized(lock) {
                    if (open) {
                        false
                    } else {
                        waiters += continuation
                        true
                    }
                }
                if (registered) {
                    continuation.invokeOnCancellation { synchronized(lock) { waiters -= continuation } }
                } else {
                    continuation.resume(Unit)
                }
            }
        }
    }

    /**
     * 一個伺服器 tick 開始，原版決定之前。
     *
     * @param simulates 這一刻是否會模擬世界。
     */
    internal fun onServerTickStart(simulates: Boolean) {
        open = simulates
    }

    /**
     * 一個伺服器 tick 結束。先通知世界模擬的工作，准許期間再恢復等待准許的協程。
     *
     * @param ran 這一刻是否有模擬世界。
     */
    internal fun onServerTickEnd(ran: Boolean) {
        if (ran) listeners.forEach { it() }
        if (!open) return
        val ready = synchronized(lock) { waiters.toList().also { waiters.clear() } }
        ready.forEach { it.resume(Unit) }
    }
}
