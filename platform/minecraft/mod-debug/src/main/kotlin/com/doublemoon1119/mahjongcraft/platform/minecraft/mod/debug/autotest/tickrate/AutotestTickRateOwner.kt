package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * 一個伺服器實例的刻速擁有者：自動測試要改這個伺服器的刻速，一律經過它取得租約。
 *
 * - 租約期間出現任何干擾（外部寫入刻速、凍結、sprint、暫停、區網開放、玩家加入、身分改變、伺服器停止）都讓租約失效，
 *   由租約的結束流程改回；不做「撤銷後繼續」。
 * - 狀態是一個原子值（[TickLeaseState]），用戶端的換算 hook 讀的就是它：只有 [TickLeaseState.Owned] 才套用。公布與撤銷是同一個
 *   CAS，所以不會在結束後又公布。
 * - 執行緒：
 *   - [register]、[close] 在用戶端（或發起的）執行緒；[poison]、[lanAttemptStarted]、[lanAttemptFinished] 任何執行緒；
 *   - 經 [AutotestTickRateOwners] 的區網開放入口不呼叫 [lanAttemptStarted]：它先遞增共用的嘗試數，再讓擁有者失效；
 *   - 其他方法只在這個伺服器的主執行緒上呼叫（取得與釋放任務、主迴圈與刻結束通知、刻速寫入的提交通知、停止路徑）。
 * - 刻速寫入的修訂號：每次提交的寫入（含同值）加一。自己發出的寫入只認那一次呼叫的第一個提交；之後的提交（例如回呼中的巢狀寫入）
 *   一律當外部寫入。
 * - 殘留責任：寫入加速間隔之前就記下基準；改回提交、外部寫入取代或伺服器停止之前一直保留。有殘留責任時拒絕新的租約。
 * - 推進閘門：取得時可以給一個閘門判斷。擁有中每刻結束時，閘門關著要基準間隔、開著要加速間隔；和公布的間隔不同時以自己的寫入改寫，
 *   提交的修訂號交給殘留責任，再以新的序號公布。用戶端確認與伺服器的窗口都跟著最新的序號；只有加速間隔的序號計入抵達與完成。
 *
 * @property control 讀寫這個伺服器的刻速。
 * @property lanAttempts 這個伺服器進行中的區網開放嘗試數；擁有者建立之前開始的嘗試也算在內。
 */
internal class AutotestTickRateOwner(private val control: Control, private val lanAttempts: AtomicInteger = AtomicInteger()) {
    /** 版本轉接：這個伺服器的刻速。 */
    interface Control {
        /** @return 基準的每刻間隔（奈秒）：1.21.1 每秒 20 刻；1.20.1 除錯設定間隔 50 毫秒。 */
        fun baselineIntervalNanos(): Long

        /**
         * 寫入每刻間隔。提交時版本轉接的 mixin 會呼叫 [onCommittedWrite]。可能在提交前或提交後丟例外。
         *
         * @param intervalNanos 每刻間隔（奈秒）。
         */
        fun write(intervalNanos: Long)

        /** @return 現在不能加速的原因（凍結、sprint、暫停、多名玩家、已開放區網）；可以時為 null。 */
        fun ineligibility(): String?
    }

    /**
     * 開始一個租約的結果。
     *
     * @property generation 新世代號；被拒時為 null。
     * @property refusal 被拒的原因；成功時為 null。
     */
    data class Registration(val generation: Long?, val refusal: String?)

    /**
     * 殘留責任。
     *
     * @property baselineNanos 要改回的基準。
     * @property ownedRevision 租約提交的修訂號；還沒提交時為 null。
     */
    private data class Residual(val baselineNanos: Long, val ownedRevision: Long?)

    /** 目前的世代狀態；還沒有任何世代時為 null。 */
    private val state = AtomicReference<TickLeaseState?>(null)

    /** 已發出的最大世代號。只在 [register] 的 CAS 成功時遞增。 */
    private var lastGeneration = 0L

    /** 是否有殘留責任；用戶端執行緒在 [register] 讀。 */
    @Volatile
    private var residualPending = false

    /** 用戶端確認：（世代, 序號）。 */
    private val clientAcknowledgement = AtomicReference<Pair<Long, Long>?>(null)

    /** 已開窗的（世代, 序號）。 */
    private val window = AtomicReference<Pair<Long, Long>?>(null)

    // 以下只在伺服器主執行緒上讀寫。

    /** 提交的刻速寫入數。 */
    private var revision = 0L

    /** 下一個提交是否是自己發出的寫入。 */
    private var pendingOwnWrite = false

    /** 自己最近一次寫入提交的修訂號；那次寫入沒有提交時為 null。 */
    private var lastOwnCommit: Long? = null

    /** 殘留責任；沒有時為 null。 */
    private var residual: Residual? = null

    /** 已發出的最大序號。 */
    private var lastSequence = 0L

    /** 上一輪排程的記號（世代, 序號）；上一輪不是以租約間隔排程時為 null。 */
    private var scheduledToken: Pair<Long, Long>? = null

    /** 這一刻是否准入，刻結束時決定是否記完成。 */
    private var admittedThisTick = false

    /** 目前世代的伺服器計數。 */
    private var arrivals = 0L
    private var openedAtArrival: Long? = null
    private var admitted = 0L
    private var completed = 0L

    /** 目前世代已記下的伺服器完成數，供其他執行緒等待；封存時的計數以 [TickLeaseState.Sealed] 為準。 */
    @Volatile
    var liveCompleted = 0L
        private set

    /** 目前世代改回提交之後、修訂號沒有再變時，以基準間隔排程的主迴圈輪數：伺服器回到原速的觀察。 */
    @Volatile
    var baselineSamplesAfterEnd = 0L
        private set

    /** 目前世代改回提交的修訂號；沒有改回時為 null。 */
    private var restoredRevision: Long? = null

    /** 主迴圈取樣之後還沒有刻結束。 */
    private var sampledSinceTickEnd = false

    /** 租約擁有中，刻結束之前沒有主迴圈取樣的刻數，供其他執行緒讀取。 */
    @Volatile
    var sampleMisses = 0L
        private set

    /** 走過 sprint 分支的刻數（這個擁有者的整個壽命）。 */
    @Volatile
    var sprintTicks = 0L
        private set

    /** 目前世代改回提交之後是否又有寫入提交（外部取代了改回的值）。只在伺服器主執行緒上讀。 */
    val restoreSuperseded: Boolean
        get() = restoredRevision?.let { it != revision } ?: false

    /** 收到的刻結束回執數（[onTickEnd]）。只在伺服器主執行緒上讀寫。 */
    var tickEnds = 0L
        private set

    /** 是否有還沒改回的殘留責任（任何執行緒）。 */
    val cleanupPending: Boolean
        get() = residualPending

    /** 伺服器停止時處理殘留責任的結果；沒有處理時為 null。 */
    var stopCleanup: TickLeaseOutcome? = null
        private set

    /** 目前世代的閘門判斷：為 true 時要基準間隔。沒有閘門時為 null。只在伺服器主執行緒上讀寫。 */
    private var gateClosed: (() -> Boolean)? = null

    /** 目前世代的加速間隔。只在伺服器主執行緒上讀寫。 */
    private var fastIntervalNanos = 0L

    /** 測試用：取得任務在寫入之後、公布之前呼叫，參數是世代號。 */
    internal var afterWriteBeforePublish: ((Long) -> Unit)? = null

    /** @return 目前的狀態；還沒有任何世代時為 null。 */
    fun state(): TickLeaseState? = state.get()

    /**
     * 登記一個新世代。
     *
     * @return 新世代號，或被拒的原因：上一個世代還沒結束、有殘留責任。
     */
    @Synchronized
    fun register(): Registration {
        if (residualPending) return Registration(generation = null, refusal = "The previous lease's tick rate is not restored yet")
        val current = state.get()
        if (current != null && current !is TickLeaseState.Ended) {
            return Registration(generation = null, refusal = "Generation ${current.generation} has not ended")
        }
        val generation = lastGeneration + 1
        if (!state.compareAndSet(current, TickLeaseState.Acquiring(generation))) {
            return Registration(generation = null, refusal = "The lease state changed during registration")
        }
        lastGeneration = generation
        baselineSamplesAfterEnd = 0L
        restoredRevision = null
        clientAcknowledgement.set(null)
        window.set(null)
        return Registration(generation = generation, refusal = null)
    }

    /**
     * 取得任務（伺服器主執行緒）：寫入加速間隔並公布。
     *
     * @param generation [register] 給的世代號。
     * @param intervalNanos 加速的每刻間隔。
     * @param gateClosed 推進閘門，在伺服器主執行緒的刻結束時呼叫；為 true 時改用基準間隔。沒有閘門時為 null，整個租約都是加速間隔。
     */
    fun runAcquire(generation: Long, intervalNanos: Long, gateClosed: (() -> Boolean)? = null) {
        if (intervalNanos <= 0L) {
            poison(generation, "The interval must be positive: $intervalNanos")
            end(generation, TickLeaseOutcome.NOT_WRITTEN, server = null, acquireError = "The interval must be positive: $intervalNanos", cleanupError = null)
            return
        }
        if (!replace(TickLeaseState.Acquiring(generation), TickLeaseState.Writing(generation))) {
            end(generation, TickLeaseOutcome.NOT_WRITTEN, server = null, acquireError = null, cleanupError = null)
            return
        }
        this.gateClosed = gateClosed
        fastIntervalNanos = intervalNanos
        try {
            acquireWriting(generation, intervalNanos)
        } catch (e: Exception) {
            // 版本轉接或回呼丟出意外的例外：記為干擾，依殘留責任改回並寫入終止結果，不留在 Writing。
            poison("The acquire task failed: $e")
            val (outcome, cleanupError) = if (residual != null) restore() else TickLeaseOutcome.NOT_WRITTEN to null
            end(generation, outcome, server = null, acquireError = e.toString(), cleanupError = cleanupError)
        }
    }

    /**
     * 結束取得任務沒有被伺服器收下的世代（任何執行緒）：任務沒有執行就沒有寫入，以 [TickLeaseOutcome.NOT_WRITTEN] 結束。只在確定取得
     * 任務沒有被收下時呼叫；世代已封存或結束時不做事（由停止路徑寫入結果）。
     *
     * @param generation 世代號。
     * @param reason 沒有收下的原因。
     */
    fun endUnaccepted(generation: Long, reason: String) {
        while (true) {
            val current = state.get() ?: return
            if (current.generation != generation || current !is TickLeaseState.Acquiring && current !is TickLeaseState.Closing) return
            val interference = (current as? TickLeaseState.Closing)?.interference
            val result = TickLeaseResult(TickLeaseOutcome.NOT_WRITTEN, interference, server = null, acquireError = reason, cleanupError = null)
            if (state.compareAndSet(current, TickLeaseState.Ended(generation, result))) return
        }
    }

    /** 已轉到 [TickLeaseState.Writing] 之後的取得流程。 */
    private fun acquireWriting(generation: Long, intervalNanos: Long) {
        resetServerCounts()
        // 先轉到 Writing 再讀區網旗標；區網開放先設旗標再讓世代失效，後到的一方一定看得到先到的一方。
        val ineligible = if (lanAttempts.get() > 0) "LAN publication in progress" else control.ineligibility()
        if (ineligible != null) {
            poison(ineligible)
            end(generation, TickLeaseOutcome.INELIGIBLE, server = null, acquireError = null, cleanupError = null)
            return
        }
        residual = Residual(baselineNanos = control.baselineIntervalNanos(), ownedRevision = null)
        residualPending = true
        val (committed, error) = ownWrite(intervalNanos)
        if (committed == null) {
            residual = null
            residualPending = false
            end(generation, TickLeaseOutcome.NOT_WRITTEN, server = null, acquireError = error, cleanupError = null)
            return
        }
        residual = residual?.copy(ownedRevision = committed)
        afterWriteBeforePublish?.invoke(generation)
        if (error == null && revision == committed) {
            val sequence = ++lastSequence
            if (replace(TickLeaseState.Writing(generation), TickLeaseState.Owned(generation, sequence, intervalNanos))) return
        }
        // 寫入時丟例外、回呼中被外部取代，或寫入期間已結束或有干擾：同一個任務裡改回。主動結束不算干擾。
        if (error != null) poison("The acquire write failed: $error")
        val (outcome, cleanupError) = restore()
        end(generation, outcome, server = null, acquireError = error, cleanupError = cleanupError)
    }

    /**
     * 要求結束一個世代（用戶端執行緒）。重複呼叫不做事。之後用戶端不再以租約間隔換算；伺服器在封存之前仍計數已排程的抵達與它們的完成。
     *
     * @param generation 世代號。
     * @return 這次呼叫把世代轉成 [TickLeaseState.Closing] 時為 `true`。
     */
    fun close(generation: Long): Boolean = transitionToClosing(generation, interference = null)

    /**
     * 記下干擾（任何執行緒）。進行中的世代立即轉成 [TickLeaseState.Closing]；已在 [TickLeaseState.Closing] 而還沒有原因時記下原因。
     *
     * @param reason 干擾的說明。
     */
    fun poison(reason: String) {
        val generation = state.get()?.generation ?: return
        transitionToClosing(generation, interference = reason)
    }

    /**
     * 記下指定世代的干擾（任何執行緒）；世代已不是目前的世代時不做事。
     *
     * @param generation 世代號。
     * @param reason 干擾的說明。
     */
    fun poison(generation: Long, reason: String) {
        transitionToClosing(generation, interference = reason)
    }

    /** 區網開放開始（呼叫它的執行緒，在開始監聽之前）：先設旗標，再讓進行中的世代失效。 */
    fun lanAttemptStarted() {
        lanAttempts.incrementAndGet()
        poison("LAN publication")
    }

    /** 區網開放結束（成功、失敗或丟例外都要呼叫）。 */
    fun lanAttemptFinished() {
        lanAttempts.decrementAndGet()
    }

    /**
     * 釋放任務（伺服器主執行緒）：封存伺服器計數，再改回。世代已結束時不做事（保留第一個結果）。
     *
     * @param generation 世代號。
     */
    fun runRelease(generation: Long) {
        transitionToClosing(generation, interference = null)
        val sealed = seal(generation) ?: return
        val (outcome, cleanupError) = restore()
        end(generation, outcome, server = sealed.server, acquireError = null, cleanupError = cleanupError)
    }

    /**
     * 伺服器停止路徑（伺服器主執行緒）：讓進行中的世代失效並以 [TickLeaseOutcome.SERVER_STOPPED] 結束；有殘留責任時嘗試改回，
     * 處置記在 [stopCleanup]。已結束的世代保留原本的結果。
     */
    fun serverStopped() {
        poison("Server stopped")
        val current = state.get()
        val sealed = current?.takeIf { it !is TickLeaseState.Ended }?.let { seal(it.generation) }
        var cleanupError: String? = null
        if (residual != null) {
            val (outcome, error) = restore()
            stopCleanup = outcome
            cleanupError = error
        }
        if (current != null) end(current.generation, TickLeaseOutcome.SERVER_STOPPED, server = sealed?.server, acquireError = null, cleanupError = cleanupError)
    }

    /**
     * 刻速寫入提交之後（伺服器主執行緒，由版本轉接的 mixin 呼叫）。
     */
    fun onCommittedWrite() {
        revision++
        if (pendingOwnWrite) {
            pendingOwnWrite = false
            lastOwnCommit = revision
            return
        }
        if (residual?.ownedRevision != null) {
            // 外部的值取代租約寫的值：責任結束，外部的值保留。
            residual = null
            residualPending = false
        }
        poison("External tick rate write")
    }

    /**
     * 主迴圈一輪開頭（伺服器主執行緒）。
     *
     * @param scheduledIntervalNanos 這一輪排下一刻用的間隔。
     * @param arrivalKnown 這一輪抵達的期限是否由上一輪的通知排定；sprint 之後或第一輪為 `false`。
     * @param frozen 世界是否凍結。
     */
    fun onLoopSample(scheduledIntervalNanos: Long, arrivalKnown: Boolean, frozen: Boolean) {
        sampledSinceTickEnd = true
        val arrival = if (arrivalKnown) scheduledToken else null
        val current = state.get()
        if (current is TickLeaseState.Ended && restoredRevision == revision && scheduledIntervalNanos == control.baselineIntervalNanos()) baselineSamplesAfterEnd++
        // 只有加速間隔的序號有排程記號：閘門關著時公布的基準間隔不算加速。
        scheduledToken = (current as? TickLeaseState.Owned)
            ?.takeIf { !frozen && scheduledIntervalNanos == it.intervalNanos && it.intervalNanos == fastIntervalNanos && revision == residual?.ownedRevision }
            ?.let { it.generation to it.sequence }
        admittedThisTick = false
        if (arrival == null || !counting(arrival.first)) return
        arrivals++
        if (window.get() != arrival) {
            // 每個序號的窗口在用戶端確認它之後的第一個抵達打開，取代前一個序號的窗口。
            if (clientAcknowledgement.get() == arrival) {
                window.set(arrival)
                if (openedAtArrival == null) openedAtArrival = arrivals
            }
            return
        }
        admitted++
        admittedThisTick = true
    }

    /** sprint 分支的一刻（伺服器主執行緒）：清掉排程記號並記為干擾。 */
    fun onSprintTick() {
        sprintTicks++
        scheduledToken = null
        poison("Sprint")
    }

    /**
     * 刻結束（伺服器主執行緒）。租約擁有中而這一刻之前沒有主迴圈取樣時記為取樣缺失（[sampleMisses]）。
     *
     * @param worldAdvanced 綁定的世界這一刻是否真的推進：主世界遊戲時間比上一次刻結束時多一（暫停與凍結時不會）。
     */
    fun onTickEnd(worldAdvanced: Boolean) {
        tickEnds++
        val current = state.get()
        if (current is TickLeaseState.Owned && !sampledSinceTickEnd) sampleMisses++
        sampledSinceTickEnd = false
        if (admittedThisTick && worldAdvanced && current != null && counting(current.generation)) {
            completed++
            liveCompleted = completed
        }
        admittedThisTick = false
        if (current is TickLeaseState.Owned) applyGate(current)
    }

    /**
     * 依閘門改寫間隔（伺服器主執行緒）。提交的寫入先交給殘留責任，所以之後公布失敗（例如用戶端已要求結束）時仍會改回。寫入沒有提交、
     * 丟出例外、被外部取代或閘門判斷丟出例外時讓租約失效。
     *
     * @param current 這一刻結束時的狀態。
     */
    private fun applyGate(current: TickLeaseState.Owned) {
        val gate = gateClosed ?: return
        val owed = residual ?: return
        if (revision != owed.ownedRevision) return
        val wanted = try {
            if (gate()) owed.baselineNanos else fastIntervalNanos
        } catch (e: Exception) {
            poison("The gate failed: $e")
            return
        }
        if (wanted == current.intervalNanos) return
        val (committed, error) = ownWrite(wanted)
        if (committed != null) residual = owed.copy(ownedRevision = committed)
        if (committed == null || error != null || revision != committed) {
            poison("The gate write failed: $error")
            return
        }
        replace(current, TickLeaseState.Owned(current.generation, ++lastSequence, wanted))
    }

    /**
     * 用戶端第一次以這個序號的間隔換算（用戶端執行緒）。序號依公布順序確認，記下最新的一個。
     *
     * @param generation 世代號。
     * @param sequence 序號。
     */
    fun acknowledgeClient(generation: Long, sequence: Long) {
        clientAcknowledgement.set(generation to sequence)
    }

    /**
     * @param generation 世代號。
     * @param sequence 序號。
     * @return 這個世代與序號的窗口是否已開（任何執行緒）。
     */
    fun windowOpen(generation: Long, sequence: Long): Boolean = window.get() == (generation to sequence)

    /**
     * 狀態等於 [expected]（以內容比較）時換成 [next]。
     *
     * @return 換成功時為 `true`。
     */
    private fun replace(expected: TickLeaseState, next: TickLeaseState): Boolean {
        val current = state.get()
        return current == expected && state.compareAndSet(current, next)
    }

    /** 讓一個世代轉成 [TickLeaseState.Closing]；已是 [TickLeaseState.Closing] 時只補記第一個干擾原因。 */
    private fun transitionToClosing(generation: Long, interference: String?): Boolean {
        while (true) {
            val current = state.get() ?: return false
            if (current.generation != generation) return false
            val next = when (current) {
                is TickLeaseState.Acquiring, is TickLeaseState.Writing -> TickLeaseState.Closing(generation, interference, sequence = null)
                is TickLeaseState.Owned -> TickLeaseState.Closing(generation, interference, current.sequence)
                is TickLeaseState.Closing -> if (interference != null && current.interference == null) current.copy(interference = interference) else return false
                is TickLeaseState.Sealed, is TickLeaseState.Ended -> return false
            }
            if (state.compareAndSet(current, next)) return current !is TickLeaseState.Closing
        }
    }

    /** 把 [TickLeaseState.Closing] 封存成 [TickLeaseState.Sealed]；不是這個世代的 [TickLeaseState.Closing] 時回傳 null。 */
    private fun seal(generation: Long): TickLeaseState.Sealed? {
        while (true) {
            val current = state.get() as? TickLeaseState.Closing ?: return null
            if (current.generation != generation) return null
            val sealed = TickLeaseState.Sealed(generation, current.interference, serverCounts())
            if (state.compareAndSet(current, sealed)) return sealed
        }
    }

    /** 寫入終止結果；已有結果時保留第一個。 */
    private fun end(generation: Long, outcome: TickLeaseOutcome, server: TickLeaseServerCounts?, acquireError: String?, cleanupError: String?) {
        while (true) {
            val current = state.get() ?: return
            if (current.generation != generation || current is TickLeaseState.Ended) return
            val interference = when (current) {
                is TickLeaseState.Closing -> current.interference
                is TickLeaseState.Sealed -> current.interference
                else -> null
            }
            val result = TickLeaseResult(outcome, interference, server, acquireError, cleanupError)
            if (state.compareAndSet(current, TickLeaseState.Ended(generation, result))) return
        }
    }

    /**
     * 依殘留責任改回基準。
     *
     * @return 處置與例外說明。
     */
    private fun restore(): Pair<TickLeaseOutcome, String?> {
        val owed = residual ?: return TickLeaseOutcome.EXTERNALLY_SUPERSEDED to null
        if (owed.ownedRevision == null) {
            residual = null
            residualPending = false
            return TickLeaseOutcome.RESTORED to null
        }
        if (revision != owed.ownedRevision) {
            residual = null
            residualPending = false
            return TickLeaseOutcome.EXTERNALLY_SUPERSEDED to null
        }
        val (committed, error) = ownWrite(owed.baselineNanos)
        if (committed == null) return TickLeaseOutcome.RESTORE_FAILED to error
        residual = null
        residualPending = false
        restoredRevision = committed
        return when {
            revision != committed -> TickLeaseOutcome.EXTERNALLY_SUPERSEDED to error
            error != null -> TickLeaseOutcome.RESTORED_WITH_ERROR to error
            else -> TickLeaseOutcome.RESTORED to null
        }
    }

    /**
     * 發出自己的一次寫入。
     *
     * @return 提交的修訂號（沒有提交時為 null）與例外說明。
     */
    private fun ownWrite(intervalNanos: Long): Pair<Long?, String?> {
        lastOwnCommit = null
        pendingOwnWrite = true
        val error = try {
            control.write(intervalNanos)
            null
        } catch (e: Exception) {
            e.toString()
        } finally {
            pendingOwnWrite = false
        }
        return lastOwnCommit to error
    }

    /** 這個世代是否還在計數：同一世代，而且還沒封存。 */
    private fun counting(generation: Long): Boolean = when (val current = state.get()) {
        is TickLeaseState.Owned -> current.generation == generation
        is TickLeaseState.Closing -> current.generation == generation
        else -> false
    }

    private fun serverCounts() = TickLeaseServerCounts(
        opened = openedAtArrival != null,
        openedAtArrival = openedAtArrival,
        admitted = admitted,
        completed = completed,
        sampleMisses = sampleMisses,
    )

    private fun resetServerCounts() {
        arrivals = 0L
        openedAtArrival = null
        admitted = 0L
        completed = 0L
        liveCompleted = 0L
        sampleMisses = 0L
        scheduledToken = null
        admittedThisTick = false
    }
}
