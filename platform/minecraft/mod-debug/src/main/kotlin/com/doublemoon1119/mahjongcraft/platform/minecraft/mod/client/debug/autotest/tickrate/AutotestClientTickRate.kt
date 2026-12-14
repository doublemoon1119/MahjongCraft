package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

/**
 * 用戶端刻速 hook 的入口：版本轉接的 mixin 呼叫這裡，這裡轉給目前的租約（[AutotestClientTickLease]）或探測計時器。
 *
 * - 沒有租約、也沒有探測時一律回傳原版的值，不改變原版行為。
 * - 探測：以一個全新的計時器、固定的時間戳呼叫真的換算（[probe]），只對那個計時器套用指定的間隔，不碰即時計時器與租約的計數。
 * - 1.21.1 的換算分支以兩個 hook 對照：`getTickTargetMillis` 開頭先算出原版會不會走到 `Math.max`（[onTickTargetEntry]），
 *   `Math.max` 的 hook 記下真的走到（[onBranchReached]）；兩者不一致記為 hook 缺失。
 * - 只在用戶端執行緒上使用。
 */
internal object AutotestClientTickRate {
    /** 目前的租約；沒有時為 null。 */
    var lease: AutotestClientTickLease? = null

    /** 探測中的計時器；沒有探測時為 null。 */
    private var probeTimer: Any? = null

    /** 探測時套用的每刻毫秒；為 null 時走原版。 */
    private var probeMillis: Float? = null

    /** 最近一次探測實際用的每刻毫秒。 */
    var probeDivisor: Float? = null
        private set

    /** 這一次換算原版是否預期走到 `Math.max`。 */
    private var expectedBranch = false

    /** 這一次換算是否真的走到 `Math.max`。 */
    private var reachedBranch = false

    /** 探測計時器的換算中，`Math.max` 的 hook 與開頭的預期對不上的次數；即時計時器的記在租約。 */
    var probeBranchMismatches = 0L
        private set

    /**
     * 1.21.1 `getTickTargetMillis` 開頭：原版這一次會不會走到 `Math.max`。
     *
     * @param expected 有世界且 `runsNormally()` 時為 `true`。
     */
    @JvmStatic
    fun onTickTargetEntry(expected: Boolean) {
        expectedBranch = expected
        reachedBranch = false
    }

    /** 1.21.1 `getTickTargetMillis` 走到 `Math.max`。 */
    @JvmStatic
    fun onBranchReached() {
        reachedBranch = true
    }

    /**
     * 計時器開始推進一幀。
     *
     * @param timer 計時器。
     * @param gameRunning 這一幀會不會換算遊戲時間。
     */
    @JvmStatic
    fun onAdvance(timer: Any, gameRunning: Boolean) {
        if (timer !== probeTimer) lease?.onAdvance(timer, gameRunning)
    }

    /**
     * 換算的每刻毫秒。
     *
     * @param timer 計時器。
     * @param vanillaMillis 原版的值。
     * @param branchFromHooks 是否以 [onTickTargetEntry] 與 [onBranchReached] 判斷有沒有走到原版會套用刻速的分支（1.21.1）；
     *   為 `false` 時一律視為走到（1.20.1）。
     * @return 要用的每刻毫秒。
     */
    @JvmStatic
    fun conversionMillis(timer: Any, vanillaMillis: Float, branchFromHooks: Boolean): Float {
        val reached = if (branchFromHooks) reachedBranch else true
        val branchMismatch = branchFromHooks && expectedBranch != reachedBranch
        if (timer === probeTimer) {
            if (branchMismatch) probeBranchMismatches++
            val millis = probeMillis?.takeIf { reached } ?: vanillaMillis
            probeDivisor = millis
            return millis
        }
        return lease?.convert(timer, vanillaMillis, reached, branchMismatch) ?: vanillaMillis
    }

    /**
     * 計時器回傳這一幀要求的刻數。
     *
     * @param timer 計時器。
     * @param requested 要求的刻數。
     */
    @JvmStatic
    fun onRequested(timer: Any, requested: Int) {
        if (timer !== probeTimer) lease?.onRequested(timer, requested)
    }

    /**
     * 用戶端刻迴圈的上限。
     *
     * @param vanillaBound 原版的上限。
     * @return 要用的上限。
     */
    @JvmStatic
    fun tickLoopBound(vanillaBound: Int): Int = lease?.tickLoopBound(vanillaBound) ?: vanillaBound

    /** 用戶端刻迴圈呼叫一次 `Minecraft.tick()` 之前。 */
    @JvmStatic
    fun beforeClientTick() {
        lease?.beforeClientTick()
    }

    /**
     * 用戶端世界的一刻。
     *
     * @param level 世界。
     * @param advancesTime 原版這一刻是否推進世界時間。
     */
    @JvmStatic
    fun onLevelTick(level: Any, advancesTime: Boolean) {
        lease?.onLevelTick(level, advancesTime)
    }

    /**
     * 用戶端世界的時間推進了一刻。
     *
     * @param level 世界。
     */
    @JvmStatic
    fun onWorldTimeAdvanced(level: Any) {
        lease?.onWorldTimeAdvanced(level)
    }

    /**
     * 以探測計時器執行一次換算。
     *
     * @param timer 全新的計時器。
     * @param millis 要套用的每刻毫秒；為 null 時走原版。
     * @param advance 以固定的時間戳推進計時器，回傳要求的刻數。
     * @return 要求的刻數與實際用的每刻毫秒。
     */
    fun probe(timer: Any, millis: Float?, advance: () -> Int): Pair<Int, Float?> {
        probeTimer = timer
        probeMillis = millis
        probeDivisor = null
        try {
            return advance() to probeDivisor
        } finally {
            probeTimer = null
            probeMillis = null
        }
    }
}
