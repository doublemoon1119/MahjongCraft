package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameplayAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.worldFrozen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.worldRanThisTick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.worldSimulatesThisTick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.worldSprinting
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.worldTimePace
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
 * - 倒數速率（[countdownPace]）與准許同時在 tick 開始時更新：世界照常模擬時是刻速換算的遊戲時間速率；不模擬或凍結中單步時為 0，
 *   因為單步之間倒數停住。
 * - 依登記順序通知倒數改變（[onCountdownChanged]）：
 *   - tick 開始時倒數速率或衝刺狀態改變，例如凍結、解除凍結、改變刻速、開始或結束衝刺；
 *   - 凍結中單步的 tick 結束時，世界模擬的工作（例如遊戲時間前進）之後，因為這一步讓倒數前進了一個 tick。
 * - 衝刺時伺服器盡快執行，倒數速率仍是設定的刻速換算，實際倒數比它快；由倒數的定期校正修正。
 * - 只在伺服器主執行緒上更新；[isOpen] 與 [countdownPace] 可從任何執行緒讀取。
 *
 * @property simulatesThisTick 判斷即將開始的伺服器 tick 是否會模擬世界。
 * @property ranThisTick 判斷剛結束的伺服器 tick 是否有模擬世界。
 * @property timePace 世界照常模擬時，每一秒實際時間經過幾秒的遊戲時間。
 * @property frozen 世界是否凍結，不論這一刻是否正在單步。
 * @property sprinting 伺服器是否正在衝刺。
 */
class WorldSimulationTicks(
    private val simulatesThisTick: (MinecraftServer) -> Boolean = ::worldSimulatesThisTick,
    private val ranThisTick: (MinecraftServer) -> Boolean = ::worldRanThisTick,
    private val timePace: (MinecraftServer) -> Double = ::worldTimePace,
    private val frozen: (MinecraftServer) -> Boolean = ::worldFrozen,
    private val sprinting: (MinecraftServer) -> Boolean = ::worldSprinting,
) : GameplayAdmission {
    /** 現在是否准許遊戲推進。還沒有 tick 開始時為 true。 */
    @Volatile
    private var open = true

    /** 目前的倒數速率。還沒有 tick 開始時為 1。 */
    @Volatile
    private var pace = 1.0

    /** 目前是否在衝刺。只在伺服器主執行緒上存取。 */
    private var sprint = false

    /** 這一個 tick 是否是凍結中的單步。只在伺服器主執行緒上存取。 */
    private var heldStep = false

    /** 倒數改變時依登記順序呼叫的工作。 */
    private val countdownListeners = CopyOnWriteArrayList<() -> Unit>()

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
        events.onServerTickStart { server ->
            val simulates = simulatesThisTick(server)
            val held = frozen(server)
            onServerTickStart(
                simulates = simulates,
                heldStep = simulates && held,
                pace = if (simulates && !held) timePace(server) else 0.0,
                sprint = sprinting(server),
            )
        }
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

    /**
     * 登記倒數改變時要做的工作，例如重送倒數。在 tick 開始或結束的事件中呼叫，不可在其中等待或推進遊戲。
     *
     * @param listener 工作。
     */
    fun onCountdownChanged(listener: () -> Unit) {
        countdownListeners += listener
    }

    /**
     * 目前每一秒實際時間，決策倒數前進幾秒。世界照常模擬時是刻速換算的速率，不模擬或凍結中單步時為 0。
     *
     * @return 倒數速率，不小於 0。
     */
    fun countdownPace(): Double = pace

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
     * @param heldStep 這一刻是否是凍結中的單步。
     * @param pace 這一刻開始的倒數速率。
     * @param sprint 這一刻開始時是否在衝刺。
     */
    private fun onServerTickStart(simulates: Boolean, heldStep: Boolean, pace: Double, sprint: Boolean) {
        open = simulates
        this.heldStep = heldStep
        if (pace == this.pace && sprint == this.sprint) return
        this.pace = pace
        this.sprint = sprint
        countdownListeners.forEach { it() }
    }

    /**
     * 一個伺服器 tick 結束。先通知世界模擬的工作，凍結中的單步再通知倒數改變，准許期間再恢復等待准許的協程。
     *
     * @param ran 這一刻是否有模擬世界。
     */
    private fun onServerTickEnd(ran: Boolean) {
        if (ran) listeners.forEach { it() }
        if (ran && heldStep) countdownListeners.forEach { it() }
        if (!open) return
        val ready = synchronized(lock) { waiters.toList().also { waiters.clear() } }
        ready.forEach { it.resume(Unit) }
    }
}
