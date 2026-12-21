package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.outsideRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * 在 AI 專用的調度器上呼叫策略，並限制等待時間與同時存在的策略工作。
 *
 * - 名額：同時存在、尚未真正結束的策略工作最多 [capacity] 個。取得名額後才建立策略工作，建立時立即登記完成回呼，由回呼釋放
 *   名額（完成回呼只會觸發一次）。工作在開始執行前就被取消時本文不會執行，回呼仍會釋放名額。不檢查取消的工作要等本文真正
 *   返回才完成，名額一直占用到那時。
 * - 等待上限：[timeout] 是等待這次結果的上限（含等待名額），不是策略會在這段時間內停止的保證。逾時後要求取消策略工作並改用
 *   固定命令。已在執行、不檢查取消的工作只丟棄結果。
 *   策略與等待的一方共用同一條執行緒時（例如 Node.js 上的 Kotlin/Wasm），策略要定期讓出執行，等待上限才會生效。
 * - 同一局：同一局同一時間只會有一次策略呼叫在執行。已有呼叫正在正常計算時，這次不決策。先前的呼叫逾時（或等待它的協程被
 *   取消）但尚未結束時，這次直接使用固定命令，直到那個呼叫結束。
 *
 * - 名額與每局記錄都屬於這個實例。
 * - 跨執行階段共用同一實例時，先前留下的不合作工作仍計入名額，同一局在它結束前使用固定命令。
 * - 呼叫端須取消先前階段等待結果的協程，避免提交舊結果。
 * - 每局記錄由完成回呼依工作識別碼清除，可能在任何執行緒上更新，以原子操作保護。
 *
 * @param dispatcher 執行策略的調度器。
 * @property capacity 同時存在、尚未結束的策略工作上限，必須大於零。
 * @property failurePolicy 判斷策略丟出的失敗能否改用固定結果。無法隔離的失敗原樣往外傳。
 * @property timeout 等待一次決策結果的上限，必須為正值。
 * @property timeouts 依對局換掉 [timeout]，例如讓自動測試的固定對局不限等待。
 * @property reporter 接收逾時與舊呼叫仍未結束的情況。
 * @property observer 接收每次有結果的決策。不需要量測時為 null。
 * @property timeSource 量測決策延遲的時間來源。
 */
@OptIn(ExperimentalAtomicApi::class)
class AiDecisionExecutor(
    dispatcher: CoroutineDispatcher,
    private val capacity: Int,
    private val failurePolicy: ExtensionFailurePolicy,
    private val timeout: Duration = DEFAULT_TIMEOUT,
    private val timeouts: AiDecisionTimeouts = AiDecisionTimeouts.DEFAULT,
    private val reporter: AiDecisionReporter = AiDecisionReporter.NONE,
    private val observer: AiDecisionObserver? = null,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    init {
        require(capacity > 0) { "AI decision capacity must be positive" }
        require(timeout.isPositive()) { "AI decision timeout must be positive" }
    }

    /** 尚未真正結束的策略工作名額。 */
    private val permits = Semaphore(capacity)

    /** 執行策略工作的作用域。不隨任何呼叫端取消，工作失敗也不影響其他工作。 */
    private val workerScope = CoroutineScope(SupervisorJob() + dispatcher)

    /** 尚未真正結束的策略工作數與它自上次讀取峰值以來的最大值。兩者一起以原子操作更新。 */
    private val strategyCalls = AtomicReference(StrategyCallCounts(unfinished = 0, peak = 0))

    /** 目前尚未真正結束的策略工作數，包含逾時後仍在執行的工作。 */
    val unfinishedStrategyCalls: Int get() = strategyCalls.load().unfinished

    /**
     * 回傳自上次呼叫以來（第一次呼叫時為建立以來）同時存在、尚未真正結束的策略工作數的最大值，並在同一個原子操作中把起算點
     * 重設為目前的數量，兩次呼叫之間開始又結束的工作也會計入。供量測使用。
     */
    fun takeUnfinishedStrategyPeak(): Int {
        while (true) {
            val current = strategyCalls.load()
            if (strategyCalls.compareAndSet(current, current.copy(peak = current.unfinished))) return current.peak
        }
    }

    /** 每局目前的策略呼叫。呼叫結束時由完成回呼移除。 */
    private val calls = AtomicReference<Map<Uuid, StrategyCall>>(emptyMap())

    /**
     * 為 [gameId] 的 [playerId] 計算一次決策。
     *
     * @param T 決策結果的型別。
     * @param gameId 對局。同一個對局同時只有一個策略呼叫。
     * @param matchId 建立決策請求時的場次識別碼，只用於回報（[AiDecisionObserver]）。
     * @param playerId 決策的 AI 玩家。
     * @param strategyKey 玩家的策略 key，只用於回報。
     * @param decide 呼叫策略的計算，在執行策略的調度器上執行。
     * @param fallback 沒有等到策略結果時使用的固定結果，在呼叫端的執行緒上計算。
     * @return 策略或固定結果。這一局已有策略呼叫正在正常計算時為 null，這次不決策。
     */
    @Suppress("SuspendFunSwallowedCancellation") // 協程被取消時先做收尾，再把取消往外丟，取消沒有被吞掉。
    suspend fun <T : Any> decide(
        gameId: Uuid,
        matchId: Uuid,
        playerId: Uuid,
        strategyKey: String?,
        decide: suspend () -> T,
        fallback: () -> T,
    ): T? {
        val start = timeSource.markNow()
        val call = StrategyCall()
        when (val claim = claim(gameId, call)) {
            Claim.Granted -> Unit
            Claim.Busy -> return null
            is Claim.Abandoned -> {
                if (claim.firstReport) outsideRule { reporter.onPreviousStillRunning(gameId, playerId, strategyKey) }
                return fallback().also { outsideRule { observer?.onDecision(gameId, matchId, AiDecisionOutcome.PREVIOUS_STILL_RUNNING, start.elapsedNow()) } }
            }
        }
        var started: Deferred<T>? = null
        val value = try {
            withTimeoutOrNull(timeouts.timeout(gameId, timeout)) {
                permits.acquire()
                // 取得名額到建立工作之間沒有掛起點，名額不會在登記完成回呼前遺失。
                countStrategyCall(+1)
                val work = workerScope.async { decide() }
                work.invokeOnCompletion {
                    countStrategyCall(-1)
                    permits.release()
                    finish(gameId, call)
                }
                started = work
                work.await()
            }
        } catch (cancellation: CancellationException) {
            abandon(gameId, call, started)
            throw cancellation
        } catch (failure: Throwable) {
            finish(gameId, call)
            if (!failurePolicy.isIsolatable(failure)) throw failure
            outsideRule { reporter.onStrategyFailed(gameId, playerId, strategyKey, failure) }
            return fallback().also { outsideRule { observer?.onDecision(gameId, matchId, AiDecisionOutcome.STRATEGY_FAILED, start.elapsedNow()) } }
        }
        if (value != null) return value.also { outsideRule { observer?.onDecision(gameId, matchId, AiDecisionOutcome.DECIDED, start.elapsedNow()) } }
        abandon(gameId, call, started)
        outsideRule { reporter.onTimedOut(gameId, playerId, strategyKey) }
        return fallback().also { outsideRule { observer?.onDecision(gameId, matchId, AiDecisionOutcome.TIMED_OUT, start.elapsedNow()) } }
    }

    /**
     * 嘗試登記一局目前的策略呼叫。
     *
     * @param gameId 對局識別碼。
     * @param call 欲登記的呼叫。
     * @return 登記成功、已有正常呼叫，或先前已放棄等待的呼叫仍未結束。
     */
    private fun claim(gameId: Uuid, call: StrategyCall): Claim {
        while (true) {
            val current = calls.load()
            val existing = current[gameId]
            val (next, claim) = when {
                existing == null -> current + (gameId to call) to Claim.Granted
                !existing.abandoned -> return Claim.Busy
                existing.reported -> return Claim.Abandoned(firstReport = false)
                else -> current + (gameId to existing.copy(reported = true)) to Claim.Abandoned(firstReport = true)
            }
            if (calls.compareAndSet(current, next)) return claim
        }
    }

    /**
     * 放棄等待策略。未建立工作時清除記錄，否則要求取消並保留記錄直到工作結束。
     *
     * @param gameId 對局識別碼。
     * @param call 欲放棄等待的呼叫。
     * @param work 已建立的策略工作。尚未建立時為 null。
     */
    private fun abandon(gameId: Uuid, call: StrategyCall, work: Deferred<*>?) {
        if (work == null) {
            finish(gameId, call)
            return
        }
        work.cancel()
        update(gameId, call) { it.copy(abandoned = true) }
    }

    /**
     * 更新尚未真正結束的策略工作數，增加時一併更新峰值。
     *
     * @param delta 數量增減值。開始工作加一，結束工作減一。
     */
    private fun countStrategyCall(delta: Int) {
        while (true) {
            val current = strategyCalls.load()
            val unfinished = current.unfinished + delta
            if (strategyCalls.compareAndSet(current, StrategyCallCounts(unfinished, maxOf(current.peak, unfinished)))) return
        }
    }

    /**
     * 清除指定呼叫的記錄。目前記錄已屬於其他呼叫時不做事。
     *
     * @param gameId 對局識別碼。
     * @param call 欲清除的呼叫。
     */
    private fun finish(gameId: Uuid, call: StrategyCall) = update(gameId, call) { null }

    /**
     * 只更新仍屬於指定呼叫的記錄。
     *
     * @param gameId 對局識別碼。
     * @param call 預期擁有目前記錄的呼叫。
     * @param transform 計算新記錄。回傳 null 代表移除，競爭更新時可能重算。
     */
    private fun update(gameId: Uuid, call: StrategyCall, transform: (StrategyCall) -> StrategyCall?) {
        while (true) {
            val current = calls.load()
            val existing = current[gameId]
            if (existing == null || existing.id !== call.id) return
            val replaced = transform(existing)
            val next = if (replaced == null) current - gameId else current + (gameId to replaced)
            if (calls.compareAndSet(current, next)) return
        }
    }

    /**
     * 一局的一次策略呼叫。
     *
     * @property id 呼叫的識別。以參考相等比較。
     * @property abandoned 等待結果的呼叫端已放棄等待，但工作尚未結束。
     * @property reported 已回報過這個未結束的呼叫。
     */
    private data class StrategyCall(
        val id: Any = Any(),
        val abandoned: Boolean = false,
        val reported: Boolean = false,
    )

    /**
     * 尚未真正結束的策略工作數。
     *
     * @property unfinished 目前的數量。
     * @property peak 自上次讀取峰值以來的最大值。
     */
    private data class StrategyCallCounts(val unfinished: Int, val peak: Int)

    /** 嘗試成為一局目前策略呼叫的結果。 */
    private sealed interface Claim {
        /** 可以呼叫策略。 */
        data object Granted : Claim

        /** 已有呼叫正在正常計算。 */
        data object Busy : Claim

        /**
         * 先前的呼叫已逾時或呼叫端已取消等待，但策略工作尚未結束。
         *
         * @property firstReport 這是第一次遇到這個未結束的呼叫，需要回報。
         */
        data class Abandoned(val firstReport: Boolean) : Claim
    }

    /** [DEFAULT_TIMEOUT] 與 [direct] 所在的伴生物件。 */
    companion object {
        /** 預設的等待上限。 */
        val DEFAULT_TIMEOUT: Duration = 5.seconds

        /** 每條 AI 執行緒可同時存在的策略工作數。多出的工作在調度器中排隊，讓執行緒保持忙碌。 */
        const val CAPACITY_PER_THREAD: Int = 2

        /**
         * 使用 [Dispatchers.Unconfined] 啟動策略：首次掛起前在呼叫端執行緒執行，恢復執行的執行緒由掛起操作決定。
         * 策略沒有掛起時同步完成，供不需要背景計算的環境（例如測試或依序推進的離線對局）使用。
         *
         * @param failurePolicy 判斷策略丟出的失敗能否改用固定結果。
         * @param reporter 接收逾時與舊呼叫仍未結束的情況。
         * @return 不主動將策略排入背景調度器的執行器。
         */
        fun direct(
            failurePolicy: ExtensionFailurePolicy,
            reporter: AiDecisionReporter = AiDecisionReporter.NONE,
        ): AiDecisionExecutor = AiDecisionExecutor(
            dispatcher = Dispatchers.Unconfined,
            capacity = Int.MAX_VALUE,
            failurePolicy = failurePolicy,
            reporter = reporter,
        )
    }
}
