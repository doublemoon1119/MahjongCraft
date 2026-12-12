package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome

/**
 * 自動測試的刻加速：在一段牌局等待期間提高伺服器的刻速（與原版 `/tick rate` 相同的機制），有牌局在推進時改回每秒 20 刻。
 *
 * - 伺服器端的演出、推進排程、決策計時與 AI 等待上限都以伺服器刻計，提高刻速會一起變快；AI 策略的實際計算、歷史寫入等背景工作
 *   仍以真實時間進行。有牌局在推進（含 AI 排隊與計算）時改回每秒 20 刻，讓 AI 得到接近原速的真實時間；是否與原速行為相同由比對驗收。
 * - 只在原版刻速為每秒 20 刻、沒有 sprint、沒有凍結時開始；這個版本不能調整刻速時不開始。
 * - 每刻結束時由呼叫端以 [onTick] 告知是否有牌局在推進、要等的事在這一刻結束時的結果，決定之後的刻速。原版在這一刻開始前已排好
 *   下一刻的時間，所以新刻速最遲在再下一刻生效：改回原速時最多多跑一個快刻。
 * - 要等的事有結果時記下那個結果，改回每秒 20 刻並不再加速。同一刻先看有沒有結果、再算上限，所以有結果的那一刻不會被算成上限用完。
 *   等待的一方以 [waitOutcome] 讀記下的結果，不自己再讀一次。
 * - 設定刻速後讀回確認；沒有生效時改回每秒 20 刻並不再加速，記為設定失敗。
 * - 刻數達到安全上限時改回每秒 20 刻並不再加速，記為上限用完。
 * - 加速中世界被凍結（例如原版 `/tick freeze`，包括單步）時改回每秒 20 刻，凍結期間的刻不算進上限也不算快刻；要等的事有結果時
 *   照常記下並不再加速。解除凍結後照常決定刻速。
 * - [stop] 改回每秒 20 刻並確認；已確認改回時重複呼叫回傳同一個結果，改回失敗時重複呼叫會再試。
 * - 加速期間只能由這個物件調整刻速。不是執行緒安全的；只在伺服器主執行緒上使用。
 *
 * @property vanilla 讀取與設定原版刻速。
 * @property fastTicksPerSecond 沒有牌局在推進時的刻速。
 * @property tickBudget 加速期間最多經過的刻數。
 */
internal class AutotestAcceleration(
    private val vanilla: VanillaTickRate,
    private val fastTicksPerSecond: Float,
    private val tickBudget: Long,
) {
    /** 原版的刻速狀態。這個版本沒有對應功能時，讀取回傳 null、設定回傳 `false`。 */
    interface VanillaTickRate {
        /** @return 每秒刻數。 */
        fun tickRate(): Float?

        /**
         * 設定每秒刻數。
         *
         * @param ticksPerSecond 每秒刻數。
         * @return 有設定時為 `true`。
         */
        fun setTickRate(ticksPerSecond: Float): Boolean

        /** @return 是否正在 sprint。 */
        fun sprinting(): Boolean?

        /** @return 是否凍結。 */
        fun frozen(): Boolean?
    }

    /** 開始的結果。 */
    enum class StartResult {
        /** 開始了。 */
        STARTED,

        /** 這個版本不能調整刻速。 */
        UNSUPPORTED,

        /** 刻速不是每秒 20 刻，或正在 sprint 或凍結，不覆蓋它。 */
        BUSY,
    }

    /** 停止的結果。 */
    enum class StopResult {
        /** 沒有開始，或已經處理過停止。 */
        NOT_RUNNING,

        /** 改回每秒 20 刻並確認。 */
        RESTORED,

        /** 設定後刻速仍不是每秒 20 刻。 */
        RESTORE_FAILED,
    }

    /** 是否已開始、還沒停止，而且還在加速：沒有記下結果、沒有用完上限、沒有設定失敗。 */
    val isAccelerating: Boolean
        get() = running && accelerating

    /** 是否用完安全上限或設定失敗而提早結束加速。 */
    val endedEarly: Boolean
        get() = tickBudgetExhausted || applyFailed

    /**
     * 是否至少有一個刻間隔以加速刻速排程：設定加速後，原版到再下一刻才用新刻速排程，所以同一段加速中要連續兩次刻結束都已是加速刻速。
     * 一旦成立就保留。
     */
    var ranFast: Boolean = false
        private set

    /** 開始的結果。還沒嘗試時為 null。 */
    private var startResult: StartResult? = null

    /** 停止的結果。 */
    private var stopResult = StopResult.NOT_RUNNING

    /** 是否已開始而且還沒停止。 */
    private var running = false

    /** 是否還在加速（沒有用完上限）。 */
    private var accelerating = false

    /** 目前設定的刻速。 */
    private var currentRate = NORMAL_TICKS_PER_SECOND

    /** 以加速刻速經過的刻數。 */
    private var fastTicks = 0L

    /** 因為有牌局在推進而以每秒 20 刻經過的刻數。 */
    private var gatedTicks = 0L

    /** 加速中因世界凍結而以每秒 20 刻經過的刻數。 */
    private var frozenTicks = 0L

    /** 改變刻速的次數。 */
    private var rateChanges = 0L

    /** 是否用完刻數上限。 */
    private var tickBudgetExhausted = false

    /** 結束時刻速已是加速刻速的刻數（全部加速區段合計）。 */
    private var ticksEndedAtFastRate = 0L

    /** 目前這一段加速中，連續結束時刻速已是加速刻速的刻數。刻速改回原速時歸零。 */
    private var fastStreak = 0L

    /** 是否有一次設定刻速沒有生效。 */
    private var applyFailed = false

    /** 要等的事在某一刻結束時的結果；還沒有結果時為 null。記下時那一刻的快刻計數已經算進 [ranFast]。 */
    private var verdict: AutotestWaitOutcome<Unit>? = null

    /**
     * 開始加速。只嘗試一次。刻速從第一次 [onTick] 起才提高。
     *
     * @return 開始的結果。
     */
    fun start(): StartResult {
        startResult?.let { return it }
        val result = when {
            vanilla.tickRate() == null -> StartResult.UNSUPPORTED
            vanilla.tickRate() != NORMAL_TICKS_PER_SECOND || vanilla.sprinting() == true || vanilla.frozen() == true -> StartResult.BUSY
            else -> StartResult.STARTED
        }
        startResult = result
        running = result == StartResult.STARTED
        accelerating = running
        return result
    }

    /**
     * 一刻結束：決定下一刻的刻速。沒有在加速時不做事。
     *
     * @param advancing 是否有牌局正在推進。
     * @param outcome 要等的事在這一刻結束時的結果，例如各桌是否都已回到房間。[AutotestWaitOutcome.Pending] 表示還沒有結果。
     */
    fun onTick(advancing: Boolean, outcome: AutotestWaitOutcome<Unit>) {
        if (!running || !accelerating) return
        if (vanilla.frozen() == true) {
            frozenTicks++
            fastStreak = 0
            if (outcome !is AutotestWaitOutcome.Pending) {
                verdict = outcome
                accelerating = false
            }
            apply(NORMAL_TICKS_PER_SECOND)
            return
        }
        if (currentRate == fastTicksPerSecond) {
            ticksEndedAtFastRate++
            fastStreak++
            if (fastStreak >= 2) ranFast = true
        } else {
            fastStreak = 0
        }
        if (advancing) gatedTicks++ else fastTicks++
        if (outcome !is AutotestWaitOutcome.Pending) {
            verdict = outcome
            accelerating = false
            apply(NORMAL_TICKS_PER_SECOND)
            return
        }
        tickBudgetExhausted = fastTicks + gatedTicks >= tickBudget
        if (tickBudgetExhausted) {
            accelerating = false
            apply(NORMAL_TICKS_PER_SECOND)
            return
        }
        apply(if (advancing) NORMAL_TICKS_PER_SECOND else fastTicksPerSecond)
    }

    /**
     * 等待的一方要看的結果：記下的結果；沒有結果而已提早結束加速時為失敗；其他情況還在等。
     *
     * @return 等待的結果。
     */
    fun waitOutcome(): AutotestWaitOutcome<Unit> = verdict ?: if (endedEarly) {
        AutotestWaitOutcome.Failed("The acceleration ended early: ${timing().values}")
    } else {
        AutotestWaitOutcome.Pending("No result at the last tick end")
    }

    /**
     * 停止加速，改回每秒 20 刻並確認。
     *
     * @return 停止的結果。
     */
    fun stop(): StopResult {
        if (startResult != StartResult.STARTED || stopResult == StopResult.RESTORED) return stopResult
        running = false
        accelerating = false
        if (vanilla.tickRate() != NORMAL_TICKS_PER_SECOND) vanilla.setTickRate(NORMAL_TICKS_PER_SECOND)
        currentRate = NORMAL_TICKS_PER_SECOND
        stopResult = if (vanilla.tickRate() == NORMAL_TICKS_PER_SECOND) StopResult.RESTORED else StopResult.RESTORE_FAILED
        return stopResult
    }

    /**
     * @return 這次加速的量測值：開始與停止的結果、刻數（依每刻結束時是否凍結、是否有牌局在推進分類，不是實際刻速）、改變刻速的次數、
     *   是否用完上限、設定失敗或在加速中有了結果，以及加速的刻速。
     */
    fun timing(): AutotestTiming = AutotestTiming(
        name = "acceleration",
        values = buildMap {
            StartResult.entries.forEach { put("start:${it.name.lowercase()}Count", if (startResult == it) 1L else 0L) }
            StopResult.entries.forEach { put("stop:${it.name.lowercase()}Count", if (stopResult == it) 1L else 0L) }
            put("fastTicks", fastTicks)
            put("gatedTicks", gatedTicks)
            put("frozenTicks", frozenTicks)
            put("rateChangesCount", rateChanges)
            put("tickBudgetExhaustedCount", if (tickBudgetExhausted) 1L else 0L)
            put("ticksEndedAtFastRate", ticksEndedAtFastRate)
            put("applyFailedCount", if (applyFailed) 1L else 0L)
            put("settledCount", if (verdict != null) 1L else 0L)
            put("fastTicksPerSecond", fastTicksPerSecond.toLong())
        },
    )

    /**
     * 刻速與目前不同時才設定，設定後讀回確認；沒有生效時改回每秒 20 刻並不再加速。
     *
     * @param ticksPerSecond 每秒刻數。
     */
    private fun apply(ticksPerSecond: Float) {
        if (ticksPerSecond == currentRate) return
        vanilla.setTickRate(ticksPerSecond)
        rateChanges++
        if (vanilla.tickRate() == ticksPerSecond) {
            currentRate = ticksPerSecond
            return
        }
        applyFailed = true
        accelerating = false
        vanilla.setTickRate(NORMAL_TICKS_PER_SECOND)
        currentRate = NORMAL_TICKS_PER_SECOND
    }

    companion object {
        /** 原版的預設刻速。 */
        const val NORMAL_TICKS_PER_SECOND = 20f
    }
}
