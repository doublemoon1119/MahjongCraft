package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTiming

/**
 * 量測用的原版 `/tick sprint`：在一段牌局等待期間讓伺服器盡快跑完最多 [budgetTicks] 刻，結束時停下。只用來估以刻計時的等待能省多少，
 * 不保證加速前後的行為相同。
 *
 * - 開始與停止都以原版的加速狀態確認，不只看指令的回傳值：原版的開始指令在取代別人的 sprint 時也回報成功，停止指令在
 *   刻數剛用完時回報失敗。
 * - 開始前已有別人的 sprint、或這個版本沒有 sprint 時不開始。
 * - [stop] 只處理這個物件開始的 sprint；停止後原版仍在加速時記為停止失敗，呼叫端應讓步驟失敗，不讓之後的步驟在加速中執行。
 * - 原版只提供「是否在加速」，分不出是誰開始的；試驗期間必須只有這個物件控制 sprint。
 * - 不是執行緒安全的；只在伺服器主執行緒上使用。
 *
 * @property runCommand 以伺服器權限執行一道指令，回傳原版的結果值。
 * @property sprinting 原版目前是否在加速；這個版本沒有 sprint 時為 null。
 * @property budgetTicks 這次 sprint 最多跑的刻數；只是安全上限。
 */
internal class AutotestSprint(
    private val runCommand: (String) -> Int,
    private val sprinting: () -> Boolean?,
    private val budgetTicks: Long,
) {
    /** 開始的結果。 */
    enum class StartResult {
        /** 開始了，原版確認正在加速。 */
        STARTED,

        /** 這個版本沒有 sprint。 */
        UNSUPPORTED,

        /** 開始前已經有別人的 sprint，不覆蓋它。 */
        ALREADY_SPRINTING,

        /** 送出指令後原版沒有在加速。 */
        REJECTED,
    }

    /** 停止的結果。 */
    enum class StopResult {
        /** 這個物件沒有開始 sprint，或已經處理過停止。 */
        NOT_RUNNING,

        /** 停止了仍在加速的 sprint，原版確認已停下。 */
        STOPPED,

        /** 停止前原版已經不在加速：刻數用完，或被別人停止。 */
        FINISHED_EARLY,

        /** 送出停止指令後原版仍在加速。 */
        STOP_FAILED,
    }

    /** 這個物件開始的 sprint 是否還沒處理停止。 */
    private var running = false

    /** 開始的結果。還沒嘗試時為 null。 */
    private var startResult: StartResult? = null

    /** 停止的結果。 */
    private var stopResult = StopResult.NOT_RUNNING

    /**
     * 開始 sprint。只嘗試一次。
     *
     * @return 開始的結果。
     */
    fun start(): StartResult {
        startResult?.let { return it }
        val result = when (sprinting()) {
            null -> StartResult.UNSUPPORTED
            true -> StartResult.ALREADY_SPRINTING
            false -> {
                runCommand("tick sprint $budgetTicks")
                if (sprinting() == true) StartResult.STARTED else StartResult.REJECTED
            }
        }
        startResult = result
        running = result == StartResult.STARTED
        return result
    }

    /**
     * 停止這個物件開始的 sprint。沒有開始或已經處理過時不送指令。
     *
     * @return 停止的結果。
     */
    fun stop(): StopResult {
        if (!running) return StopResult.NOT_RUNNING
        running = false
        stopResult = if (sprinting() != true) {
            StopResult.FINISHED_EARLY
        } else {
            runCommand("tick sprint stop")
            if (sprinting() == true) StopResult.STOP_FAILED else StopResult.STOPPED
        }
        return stopResult
    }

    /** @return 這次試驗的量測值：開始與停止的結果（各結果一個計數）以及刻數上限。 */
    fun timing(): AutotestTiming = AutotestTiming(
        name = "sprint",
        values = buildMap {
            StartResult.entries.forEach { put("start:${it.name.lowercase()}Count", if (startResult == it) 1L else 0L) }
            StopResult.entries.forEach { put("stop:${it.name.lowercase()}Count", if (stopResult == it) 1L else 0L) }
            put("budgetTicks", budgetTicks)
        },
    )
}
