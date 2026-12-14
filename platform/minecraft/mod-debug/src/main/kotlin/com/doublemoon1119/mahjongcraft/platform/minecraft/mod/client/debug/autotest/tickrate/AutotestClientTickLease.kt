package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseState
import java.util.concurrent.Executor

/**
 * 用戶端持有的一個刻速租約：決定即時計時器這一幀用哪個間隔換算，並把准入的批次、執行與世界時間推進記給它。
 *
 * - 只在擁有者的狀態是這個世代的 [TickLeaseState.Owned]、計時器是綁定的即時計時器、世界走到原版換算分支、身分沒變、柵欄沒擋時套用。
 * - 每個序號第一個以它換算的幀向擁有者確認，本身不准入；之後窗口已開時換算的批次才准入，執行時再確認狀態與世界。
 * - 批次執行中狀態離開 [TickLeaseState.Owned] 或身分改變時，把這一幀剩下的加速刻截掉：已開始的那一刻照常跑完。
 * - 身分（世界、連線、整合伺服器）在每一幀開始、每次換算、刻迴圈上限與准入時比對；換掉時在封存之前讓擁有者失效。比對的是抓住的
 *   實例，新的世界與連線一定是新的實例，所以換掉之後不會再對上。
 * - 每個 hook 都有獨立的觀察對照，以幀或刻為單位結算，對不上時記在 [AutotestClientTickCounts.hookMismatches]：
 *   - 遊戲進行中的一幀恰好換算一次，每次換算恰好回傳一次要求的刻數；
 *   - 刻迴圈至少判斷一次上限，實際執行數等於上限給的數；
 *   - 世界推進時間的每一刻都有時間推進的回執，回執不會多出來。
 * - 除了 [barrier] 之外只在用戶端執行緒上使用。
 *
 * @property owner 整合伺服器的刻速擁有者。
 * @property generation 世代號。
 * @property server 抓住的整合伺服器，用來送出伺服器工作與比對身分。
 * @property serverAlive 抓住的伺服器主執行緒是否還活著。
 * @property liveTimer 用戶端的即時計時器。
 * @property level 綁定的用戶端世界。
 * @property identityChange 用戶端的世界、連線或整合伺服器換掉時回傳說明；沒換時回傳 null。
 */
internal class AutotestClientTickLease(
    val owner: AutotestTickRateOwner,
    val generation: Long,
    val server: Executor,
    val serverAlive: () -> Boolean,
    private val liveTimer: Any,
    private val level: Any,
    private val identityChange: () -> String?,
) {
    /**
     * 這一幀的批次。
     *
     * @property fast 是否以租約間隔換算；只有這種批次會被截掉。
     * @property admitted 是否准入。
     * @property requested 要求的刻數。
     */
    private class Batch(val fast: Boolean, val admitted: Boolean, val requested: Int) {
        /** 截掉時已執行的刻數；沒有截掉時為 null。 */
        var cutAt: Int? = null

        /** 這一幀的刻迴圈上限判斷次數。 */
        var boundChecks = 0
    }

    /** 柵欄：為 `true` 時即時計時器改用原版間隔，記為被擋。任何執行緒都可以設定。 */
    @Volatile
    var barrier = false

    /** 是否已要求結束；之後不再套用、不再計數。 */
    private var closed = false

    /** 是否已要求結束。 */
    val isClosed: Boolean
        get() = closed

    /** 已確認的序號。 */
    private var acknowledgedSequence: Long? = null

    /** 這一幀是否推進遊戲時間（計時器開始推進時的獨立觀察）。 */
    private var frameRunning = false

    /** 這一幀的換算次數。 */
    private var frameConversions = 0

    /** 這一幀回傳要求刻數的次數。 */
    private var frameReturns = 0

    /** 這一幀的換算是否以租約間隔進行，以及是否准入；沒有加速換算時為 null。 */
    private var fastConversion: Boolean? = null

    /** 這一幀的批次；這一幀還沒回傳要求的刻數時為 null。 */
    private var batch: Batch? = null

    /** 這一幀已執行的用戶端刻數。 */
    private var frameExecuted = 0

    /** 這一刻是否准入。 */
    private var tickAdmitted = false

    /** 世界這一刻推進時間、還沒收到時間推進的回執。 */
    private var awaitingWorldTime = false

    /** 這個世界刻是否算准入的完成。 */
    private var levelTickAdmitted = false

    /** 第一次觀察到的身分改變；沒有時為 null。 */
    private var identityLost: String? = null

    /** 准入的刻中綁定世界時間推進的刻數，供等待讀取。 */
    val liveCompletions: Long
        get() = completions

    /** 柵欄擋下的幀數，供等待讀取。 */
    val liveBlocked: Long
        get() = blockedConversions

    /** 結束後即時計時器以原版間隔換算的次數。 */
    var conversionsAfterClose = 0L
        private set

    /** 結束後即時計時器開始推進、而且推進遊戲時間的幀數（換算 hook 之外的獨立觀察）。 */
    var runningFramesAfterClose = 0L
        private set

    private var fastConversions = 0L
    private var blockedConversions = 0L
    private var admittedBatches = 0L
    private var requestedTicks = 0L
    private var executedTicks = 0L
    private var overCapTicks = 0L
    private var truncatedTicks = 0L
    private var completions = 0L
    private val hookMismatches = sortedMapOf<String, Long>()
    private val hookCalls = sortedMapOf<String, Long>()

    /**
     * 即時計時器開始推進一幀（獨立觀察）：結算上一幀，並比對身分。
     *
     * @param timer 計時器。
     * @param gameRunning 這一幀是否推進遊戲時間（會走到換算）。
     */
    fun onAdvance(timer: Any, gameRunning: Boolean) {
        if (timer !== liveTimer) return
        settleFrame()
        checkIdentity()
        count("advance")
        if (gameRunning) count("advance-running")
        if (gameRunning && closed) runningFramesAfterClose++
        frameRunning = gameRunning
    }

    /**
     * 即時計時器換算這一幀的經過時間。
     *
     * @param timer 計時器。
     * @param vanillaMillis 原版的每刻毫秒。
     * @param reachedBranch 這一幀是否走到原版會套用刻速的分支（1.21.1 有世界且 `runsNormally()`；1.20.1 一律為真）。
     * @param branchMismatch 原版分支的預期與實際是否對不上（1.21.1 的獨立觀察；1.20.1 一律為 `false`）。
     * @return 要用的每刻毫秒。
     */
    fun convert(timer: Any, vanillaMillis: Float, reachedBranch: Boolean, branchMismatch: Boolean = false): Float {
        if (timer !== liveTimer) return vanillaMillis
        count("denominator")
        if (branchMismatch) mismatch("tick-target-branch", 1)
        frameConversions++
        fastConversion = null
        if (closed) {
            conversionsAfterClose++
            return vanillaMillis
        }
        if (!checkIdentity()) return vanillaMillis
        val state = owner.state() as? TickLeaseState.Owned
        if (state == null || state.generation != generation || !reachedBranch) return vanillaMillis
        if (barrier) {
            blockedConversions++
            return vanillaMillis
        }
        fastConversions++
        val first = acknowledgedSequence != state.sequence
        if (first) {
            acknowledgedSequence = state.sequence
            owner.acknowledgeClient(generation, state.sequence)
        }
        fastConversion = !first && owner.windowOpen(generation, state.sequence)
        return (state.intervalNanos.toDouble() / NANOS_PER_MILLI).toFloat()
    }

    /**
     * 即時計時器回傳這一幀要求的刻數。
     *
     * @param timer 計時器。
     * @param requested 要求的刻數。
     */
    fun onRequested(timer: Any, requested: Int) {
        if (timer !== liveTimer) return
        count("requested")
        frameReturns++
        val conversion = fastConversion
        fastConversion = null
        val next = Batch(fast = conversion != null, admitted = conversion == true && !closed, requested = requested)
        batch = next
        if (next.admitted) {
            admittedBatches++
            requestedTicks += requested
            overCapTicks += (requested - VANILLA_TICKS_PER_FRAME).coerceAtLeast(0)
        }
    }

    /**
     * 用戶端刻迴圈的上限判斷（每圈都會重算）。
     *
     * @param vanillaBound 原版的上限。
     * @return 要用的上限。
     */
    fun tickLoopBound(vanillaBound: Int): Int {
        val current = batch ?: return vanillaBound
        count("tick-loop-bound")
        current.boundChecks++
        // 原版間隔的批次也比對身分（不截掉），讓換算之後、刻迴圈之前的身分改變立即記下。
        if (!closed) checkIdentity()
        if (current.fast && current.cutAt == null && !stillOwned()) {
            current.cutAt = frameExecuted
            if (current.admitted && !closed) truncatedTicks += (vanillaBound - frameExecuted).coerceAtLeast(0)
        }
        return current.cutAt?.let { minOf(vanillaBound, it) } ?: vanillaBound
    }

    /** 用戶端刻迴圈呼叫一次 `Minecraft.tick()` 之前。 */
    fun beforeClientTick() {
        // 不論批次與分類都先比對身分，讓上限判斷之後、這一刻之前的身分改變立即記下。
        val identityKept = closed || checkIdentity()
        val current = batch ?: return
        count("client-tick")
        settleWorldTime()
        frameExecuted++
        tickAdmitted = current.admitted && current.cutAt == null && !closed && identityKept
        if (tickAdmitted) executedTicks++
    }

    /**
     * 用戶端世界的一刻（獨立觀察）。
     *
     * @param receiver 世界。
     * @param advancesTime 原版這一刻是否推進世界時間（1.21.1 `runsNormally()`；1.20.1 一律為真）。
     */
    fun onLevelTick(receiver: Any, advancesTime: Boolean) {
        if (!closed) checkIdentity()
        if (receiver !== level) return
        count("level-tick")
        settleWorldTime()
        awaitingWorldTime = advancesTime
        levelTickAdmitted = advancesTime && tickAdmitted && stillOwned()
    }

    /**
     * 用戶端世界的時間推進了一刻。
     *
     * @param receiver 世界。
     */
    fun onWorldTimeAdvanced(receiver: Any) {
        if (receiver !== level) return
        count("world-time")
        if (!awaitingWorldTime) mismatch("world-time", 1)
        awaitingWorldTime = false
        if (levelTickAdmitted) completions++
        levelTickAdmitted = false
    }

    /**
     * 目前已知的 hook 失效，供等待時立即結束。
     *
     * @return 對不上的 hook 與次數；都對得上時為 null。
     */
    fun liveHookFailure(): String? = hookMismatches.takeIf { it.isNotEmpty() }?.let { "Client hook mismatches: $it" }

    /**
     * 比對身分；換掉時在封存之前讓擁有者失效（任何狀態，只要還沒封存）。
     *
     * @return 身分沒變時為 `true`。
     */
    fun checkIdentity(): Boolean {
        val change = identityLost ?: identityChange() ?: return true
        identityLost = change
        owner.poison(generation, change)
        return false
    }

    /**
     * 要求結束（用戶端執行緒）：先讓擁有者的狀態轉成結束中，再讀出計數快照；之後加速的換算與准入都不再發生，快照之後的 hook
     * 對照仍記在這個物件上，但不影響已讀出的快照。
     *
     * 用戶端的工作在計時器推進之後、刻迴圈之前執行，所以呼叫時這一幀的批次還沒執行：這一幀的換算與刻迴圈不結算，它准入而還沒
     * 執行、也還沒截掉的刻記在 [AutotestClientTickCounts.inFlightAdmittedTicks]，之後因租約已結束而截掉。上一刻缺的世界時間回執
     * 在這裡結算。
     *
     * @return 用戶端的計數。
     */
    fun close(): AutotestClientTickCounts {
        owner.close(generation)
        closed = true
        settleWorldTime()
        val inFlight = batch?.takeIf { it.admitted && it.cutAt == null }?.let { minOf(it.requested, VANILLA_TICKS_PER_FRAME) - frameExecuted }?.coerceAtLeast(0) ?: 0
        return AutotestClientTickCounts(
            fastConversions = fastConversions,
            blockedConversions = blockedConversions,
            admittedBatches = admittedBatches,
            requestedTicks = requestedTicks,
            executedTicks = executedTicks,
            overCapTicks = overCapTicks,
            truncatedTicks = truncatedTicks,
            inFlightAdmittedTicks = inFlight.toLong(),
            completions = completions,
            hookMismatches = hookMismatches.toMap(),
            hookCalls = hookCalls.toMap(),
        )
    }

    /** 上一個推進時間的世界刻沒有收到時間推進的回執時記下。 */
    private fun settleWorldTime() {
        if (awaitingWorldTime) mismatch("world-time", 1)
        awaitingWorldTime = false
    }

    /** 結算上一幀：換算與回傳各恰好一次、上限判斷有執行、實際執行數等於上限給的數，上一刻的世界時間回執。 */
    private fun settleFrame() {
        settleWorldTime()
        val expectedConversions = if (frameRunning) 1 else 0
        if (frameConversions != expectedConversions) mismatch("denominator", 1)
        if (frameReturns != frameConversions) mismatch("requested", 1)
        val previous = batch
        if (previous != null) {
            if (previous.boundChecks == 0) mismatch("tick-loop-bound", 1)
            val allowed = minOf(previous.requested, VANILLA_TICKS_PER_FRAME).let { bound -> previous.cutAt?.let { minOf(bound, it) } ?: bound }
            if (frameExecuted != allowed) mismatch("client-tick", 1)
        }
        frameRunning = false
        frameConversions = 0
        frameReturns = 0
        fastConversion = null
        batch = null
        frameExecuted = 0
        tickAdmitted = false
    }

    /** @return 擁有者仍是這個世代的 [TickLeaseState.Owned]、身分沒變、還沒要求結束。 */
    private fun stillOwned(): Boolean {
        if (closed || !checkIdentity()) return false
        val state = owner.state()
        return state is TickLeaseState.Owned && state.generation == generation
    }

    private fun count(hook: String) {
        hookCalls.merge(hook, 1L, Long::plus)
    }

    private fun mismatch(hook: String, amount: Long) {
        hookMismatches.merge(hook, amount, Long::plus)
    }

    private companion object {
        /** 每毫秒的奈秒數。 */
        const val NANOS_PER_MILLI = 1_000_000.0

        /** 原版每幀最多執行的用戶端刻數。 */
        const val VANILLA_TICKS_PER_FRAME = 10
    }
}
