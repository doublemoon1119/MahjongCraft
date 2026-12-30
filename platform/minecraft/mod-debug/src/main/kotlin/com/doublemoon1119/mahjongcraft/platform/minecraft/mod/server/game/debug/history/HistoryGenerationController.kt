package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryTransferResult
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryMatchRunner
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryMatchRuntime
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryProgress
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryGenerationReceipt
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.HistoryGenerationRuntimeFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.HistoryGenerationStartResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixture
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtureRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtureRuntimeFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtures
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.scenario.HeadlessHistoryScenarios
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryOutboxWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * 管理單一存檔的有界歷史生成批次。來源只在 SQLite 寫入確認後清除事件。
 *
 * @property writer 唯一正式 outbox writer 與 session 邊界。
 * @property runtimeFactory 隔離 Flow 組裝入口。
 * @property fixtureRuntimeFactory 測試牌譜的隔離對局組裝入口。
 * @property store 正式待寫佇列，僅讀取提交確認與固定記錄決策。
 * @property configState 開始前檢查的有效 server 設定。
 * @property scope 隨伺服器 session 取消的應用作用域。
 * @property dispatchers 背景對局計算使用的調度器。
 * @property limits 一批生成的時間上限。
 * @property clock 中止紀錄的結束時間使用的時鐘。
 * @property timeSource 量測批次經過時間使用的時間來源。
 */
class HistoryGenerationController(
    private val writer: HistoryOutboxWriter,
    private val runtimeFactory: HistoryGenerationRuntimeFactory,
    private val fixtureRuntimeFactory: HistoryFixtureRuntimeFactory,
    private val store: AuthoritativeStateStore,
    private val configState: MinecraftServerConfigState,
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
    private val limits: HistoryGenerationLimits = HistoryGenerationLimits(),
    private val clock: Clock = Clock.System,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    /** 安全的生成診斷，不輸出玩家或牌面。 */
    private val logger = mahjongCraftLogger(HistoryGenerationController::class)

    /** 原子發布的最新進度。 */
    private val state = MutableStateFlow<HistoryGenerationProgress?>(null)

    /** 保護開始要求的核對與發布，避免建立多批工作。鎖內不等待舊批次，也不讀取寫入端狀態。 */
    private val startMutex = Mutex()

    /** 場間取消要求，不取消當前對局。 */
    private val cancellationRequested = AtomicBoolean(false)

    /** 目前或已完成的工作。 */
    @Volatile private var job: Job? = null

    /** 進度所屬的固定 session，切換後不對外顯示。 */
    @Volatile private var sessionId: Uuid? = null

    /**
     * 驗證政策及 session 後啟動一批工作。
     *
     * @param scenarioId 場長情境 ID。
     * @param count 要求場數，限制為 1 至 100。
     * @param expectedSessionId 要求發出時所屬的存檔 session。
     * @return 開始或拒絕的安全原因。
     */
    suspend fun start(scenarioId: String, count: Int, expectedSessionId: Uuid? = writer.currentSessionId): HistoryGenerationStartResult {
        require(count in 1..MAX_MATCHES) { "History generation count must be between 1 and 100" }
        val scenario = HeadlessHistoryScenarios.find(scenarioId)
            ?: return HistoryGenerationStartResult.InvalidScenario
        return startBatch(scenario.identifier, count, expectedSessionId, create = { runtimeFactory.create(scenario) }, verify = {})
    }

    /**
     * 驗證政策及 session 後產生一份測試牌譜。整場打完後確認腳本全部照順序執行完。
     *
     * @param fixtureId 測試牌譜的識別碼。
     * @param expectedSessionId 要求發出時所屬的存檔 session。
     * @return 開始或拒絕的安全原因。
     */
    suspend fun startFixture(fixtureId: String, expectedSessionId: Uuid? = writer.currentSessionId): HistoryGenerationStartResult {
        val fixture = HistoryFixtures.find(fixtureId) ?: return HistoryGenerationStartResult.InvalidScenario
        return startFixture(fixture, expectedSessionId)
    }

    /**
     * 驗證政策及 session 後產生 [fixture]，不必是登記的測試牌譜。整場打完後確認腳本全部照順序執行完。
     *
     * @param fixture 測試牌譜。
     * @param expectedSessionId 要求發出時所屬的存檔 session。
     * @return 開始或拒絕的安全原因。
     */
    suspend fun startFixture(fixture: HistoryFixture, expectedSessionId: Uuid? = writer.currentSessionId): HistoryGenerationStartResult = startBatch(fixture.id, 1, expectedSessionId, create = { fixtureRuntimeFactory.createFixture(fixture) }, verify = { (it as HistoryFixtureRuntime).verify() })

    /**
     * 驗證政策及 session 後啟動一批工作。
     *
     * - 前一個 session 留下的批次在鎖外取消並等它結束；寫入端狀態也在鎖外讀取。
     * - 發布新批次前在鎖內重新核對 session、執行中的批次與政策；這段期間有別的要求先開始時回報 busy。
     *
     * @param label 進度顯示的情境或測試牌譜識別碼。
     * @param count 要求場數。
     * @param expectedSessionId 要求發出時所屬的存檔 session。
     * @param create 建立一場隔離對局。
     * @param verify 整場打完、封存之前的額外檢查。失敗時這批以驗證錯誤停止。
     * @return 開始或拒絕的安全原因。
     */
    private suspend fun startBatch(
        label: String,
        count: Int,
        expectedSessionId: Uuid?,
        create: suspend () -> HeadlessHistoryMatchRuntime,
        verify: (HeadlessHistoryMatchRuntime) -> Unit,
    ): HistoryGenerationStartResult {
        while (true) {
            val admission = startMutex.withLock { admit(expectedSessionId) }
            val session = when (admission) {
                is StartAdmission.Rejected -> return admission.result
                is StartAdmission.Admitted -> admission.session
            }
            admission.staleJob?.cancelAndJoin()
            val policy = configState.current.history
            if (!policy.enabled || !policy.includeAiMatches) return HistoryGenerationStartResult.PolicyRejected
            val status = writer.status()
            if (!status.databaseConnected || status.storagePaused) return HistoryGenerationStartResult.StorageUnavailable
            val published = startMutex.withLock {
                // 鎖外等待期間 session、執行中的批次或政策都可能改變，發布前重新核對。
                when (val recheck = admit(expectedSessionId)) {
                    is StartAdmission.Rejected -> return@withLock recheck.result
                    is StartAdmission.Admitted -> if (recheck.staleJob != null) return@withLock null
                }
                val current = configState.current.history
                if (!current.enabled || !current.includeAiMatches) return@withLock HistoryGenerationStartResult.PolicyRejected
                scope.coroutineContext.ensureActive()
                cancellationRequested.set(false)
                sessionId = session
                val batchId = Uuid.random()
                state.value = HistoryGenerationProgress(batchId = batchId, scenarioId = label, requested = count)
                job = scope.launch(dispatchers.default, start = CoroutineStart.LAZY) { runBatch(count, session, create, verify) }
                job?.start()
                HistoryGenerationStartResult.Started(batchId)
            }
            // 等待期間又有前一個 session 的批次時重來一輪。
            if (published != null) return published
        }
    }

    /**
     * 在 [startMutex] 內核對 session 與目前的批次，不等待。
     *
     * @param expectedSessionId 要求發出時所屬的存檔 session。
     * @return 拒絕原因，或可繼續時的 session 與需要先在鎖外結束的前一個 session 的批次。
     */
    private fun admit(expectedSessionId: Uuid?): StartAdmission {
        val session = writer.currentSessionId ?: return StartAdmission.Rejected(HistoryGenerationStartResult.SessionUnavailable)
        if (expectedSessionId != session || !writer.isCurrentSession(session)) {
            return StartAdmission.Rejected(HistoryGenerationStartResult.SessionUnavailable)
        }
        // 已取消但還在收尾的批次仍算未結束：收尾會更新共用的進度。
        val current = job?.takeUnless { it.isCompleted }
        if (current != null && sessionId == session) return StartAdmission.Rejected(HistoryGenerationStartResult.Busy)
        return StartAdmission.Admitted(session, current)
    }

    /**
     * 要求目前場次完成後停止，不回滾已提交事件。
     *
     * @return 是否存在目前 session 的執行中批次。
     */
    internal fun cancel(): Boolean {
        if (!writer.isCurrentSession(sessionId) || job?.isActive != true) return false
        cancellationRequested.set(true)
        state.update { it?.copy(cancelRequested = true) }
        return true
    }

    /**
     * 讀取目前 session 的最新安全進度。
     *
     * @return 最新進度，或沒有同 session 批次時的 null。
     */
    internal fun snapshot(): HistoryGenerationProgress? = state.value.takeIf { writer.isCurrentSession(sessionId) }

    /**
     * 等指定批次的工作完全結束，包含更新進度之後的收尾；結束後可以馬上開始下一批。
     *
     * @param batchId 開始時取得的批次識別碼。
     * @return 結束後以 [snapshot] 讀到的進度。目前的批次已不是這一批時不等待，回傳的進度屬於別的批次或為 null。
     */
    internal suspend fun awaitBatchFinished(batchId: Uuid): HistoryGenerationProgress? {
        startMutex.withLock { job.takeIf { state.value?.batchId == batchId } }?.join()
        return snapshot()
    }

    /**
     * 在批次時間限制內逐場計算及封存。
     *
     * @param count 要求場數。
     * @param session 開始時固定的存檔 session。
     * @param create 建立一場隔離對局。
     * @param verify 整場打完、封存之前的額外檢查。
     */
    // 只有這一批自己的時間上限到期（TimeoutCancellationException）記為逾時後結束；外部的取消記下失敗後照樣往外丟。
    @Suppress("SuspendFunSwallowedCancellation")
    private suspend fun runBatch(
        count: Int,
        session: Uuid,
        create: suspend () -> HeadlessHistoryMatchRuntime,
        verify: (HeadlessHistoryMatchRuntime) -> Unit,
    ) {
        val started = timeSource.markNow()
        var activeRuntime: HeadlessHistoryMatchRuntime? = null
        val completed = mutableSetOf<Uuid>()
        val archived = mutableSetOf<Uuid>()
        val pruned = mutableSetOf<Uuid>()
        val samples = mutableMapOf<Uuid, Long>()
        try {
            withTimeout(limits.batchTimeout) {
                val before = managed(session) { writer.generationReceipt(emptySet(), session) }
                state.update { it?.copy(diskBefore = before.disk, diskAfter = before.disk) }
                repeat(count) {
                    if (cancellationRequested.get()) return@withTimeout
                    requireSession(session)
                    activeRuntime = withTimeout(limits.matchTimeout) { create() }
                    val runtime = checkNotNull(activeRuntime)
                    val game = checkNotNull(runtime.currentGame()) { "Generated match has no opening game" }
                    if (!managed(session) { writer.beginGeneration(game, session) }) {
                        val policy = configState.current.history
                        val failure = if (!policy.enabled || !policy.includeAiMatches) HistoryGenerationFailure.POLICY else HistoryGenerationFailure.STORAGE
                        throw GenerationStopped(failure)
                    }
                    state.update { it?.copy(pending = 1, elapsed = started.elapsedNow()) }
                    withTimeout(limits.matchTimeout) {
                        HeadlessHistoryMatchRunner(runtime, limits.runner).events().collect { batch ->
                            requireSession(session)
                            if (batch.events.isNotEmpty()) {
                                submitAndConfirm(batch, session)
                                runtime.store.acknowledgeHistoryEvents(batch.events.mapTo(mutableSetOf()) { it.matchId to it.sequence })
                            } else if (batch.terminal) {
                                val terminal = checkNotNull(batch.snapshot.historyRecordingState.terminalByMatchId[batch.matchId]) {
                                    "Generated match has no authoritative terminal evidence"
                                }
                                check(terminal.completed) { "Generated match did not complete normally" }
                                verify(runtime)
                                completed += batch.matchId
                                val receipt = managed(session) { writer.finishGeneration(batch.matchId, terminal, session) }
                                recordReceipt(receipt, archived, pruned, samples)
                                check(batch.matchId in archived || batch.matchId in pruned) { "Generated match has no archive receipt" }
                            }
                            state.update { it?.copy(elapsed = started.elapsedNow()) }
                        }
                    }
                    activeRuntime = null
                    val receipt = managed(session) { writer.generationReceipt(completed, session) }
                    recordReceipt(receipt, archived, pruned, samples)
                    state.update {
                        it?.copy(
                            generated = completed.size,
                            archived = archived.size,
                            pruned = pruned.size,
                            pending = buildSet {
                                addAll(completed)
                                removeAll(archived)
                                removeAll(pruned)
                            }.size,
                            diskAfter = receipt.disk,
                            replayBytes = samples.values.sum(),
                            largestReplayBytes = samples.values.maxOrNull() ?: 0L,
                            replaySampleCount = samples.size,
                            archivedMatchIds = archived.map(Uuid::toString),
                            elapsed = started.elapsedNow(),
                        )
                    }
                }
            }
            logger.info("History generation batch finished: generated={}, archived={}, pruned={}, replayBytes={}", completed.size, archived.size, pruned.size, samples.values.sum())
        } catch (_: TimeoutCancellationException) {
            markFailure(HistoryGenerationFailure.TIMEOUT)
            logger.warn("History generation batch exceeded its time limit")
        } catch (cancelled: CancellationException) {
            markFailure(HistoryGenerationFailure.SESSION)
            throw cancelled
        } catch (stopped: GenerationStopped) {
            markFailure(stopped.failure)
            logger.warn("History generation batch stopped: reason={}", stopped.failure)
        } catch (error: Exception) {
            markFailure(HistoryGenerationFailure.VALIDATION)
            logger.error("History generation batch failed validation", error)
        } finally {
            withContext(NonCancellable) {
                val runtime = activeRuntime
                if (runtime != null) {
                    withTimeoutOrNull(limits.writerTimeout) {
                        writer.abortGeneration(runtime.matchId(), HistoryRecordingTerminal(clock.now().toEpochMilliseconds(), false, runtime.venueId), session)
                    }
                }
                state.update {
                    it?.copy(
                        running = false,
                        elapsed = started.elapsedNow(),
                        generated = completed.size,
                        archived = archived.size,
                        pruned = pruned.size,
                        replayBytes = samples.values.sum(),
                        largestReplayBytes = samples.values.maxOrNull() ?: 0L,
                        replaySampleCount = samples.size,
                        archivedMatchIds = archived.map(Uuid::toString),
                    )
                }
            }
        }
    }

    /**
     * 追加完整批次，等待正式 outbox 的精確 SQLite 確認後才返回。
     *
     * @param batch 一步產生的完整交易批次。
     * @param session 固定存檔 session。
     */
    private suspend fun submitAndConfirm(batch: HeadlessHistoryProgress, session: Uuid) = withTimeout(limits.writerTimeout) {
        val ids = batch.events.mapTo(mutableSetOf()) { it.matchId to it.sequence }
        while (true) {
            when (managed(session) { writer.appendGeneration(batch.matchId, batch.events, session) }) {
                HistoryTransferResult.STOPPED -> throw GenerationStopped(recordingFailure(batch.matchId))
                HistoryTransferResult.WAITING_FOR_CAPACITY -> delay(RETRY_INTERVAL)
                HistoryTransferResult.ACCEPTED -> break
            }
        }
        while (true) {
            requireSession(session)
            val recording = store.snapshot().historyRecordingState
            if (recording.decisionsByMatchId[batch.matchId] != HistoryRecordingDecision.RECORDING) {
                throw GenerationStopped(recordingFailure(batch.matchId))
            }
            if (recording.pendingEvents.none { (it.matchId to it.sequence) in ids }) break
            delay(RETRY_INTERVAL)
        }
    }

    /**
     * 將權威的固定停止決策轉為批次回報原因。
     *
     * @param matchId 被停止的生成場次。
     * @return 設定停止或儲存停止分類。
     */
    private suspend fun recordingFailure(matchId: Uuid): HistoryGenerationFailure = if (store.snapshot().historyRecordingState.decisionsByMatchId[matchId] == HistoryRecordingDecision.STOPPED_CONFIG_DISABLED) {
        HistoryGenerationFailure.POLICY
    } else {
        HistoryGenerationFailure.STORAGE
    }

    /**
     * 重試忙碌要求，其他管理失敗明確停止。不自行重新開庫。
     *
     * @param session 固定存檔 session。
     * @param operation 唯一 writer 的型別化工作。
     * @return 工作成功值。
     */
    private suspend fun <T> managed(session: Uuid, operation: suspend () -> HistoryManagementResult<T>): T = withTimeout(limits.writerTimeout) {
        while (true) {
            requireSession(session)
            when (val result = operation()) {
                is HistoryManagementResult.Success -> return@withTimeout result.value
                is HistoryManagementResult.Busy -> delay(RETRY_INTERVAL)
                HistoryManagementResult.SessionChanged -> throw GenerationStopped(HistoryGenerationFailure.SESSION)
                is HistoryManagementResult.Disconnected -> throw GenerationStopped(HistoryGenerationFailure.STORAGE)
                is HistoryManagementResult.Failed -> throw GenerationStopped(HistoryGenerationFailure.STORAGE)
            }
        }
        @Suppress("UNREACHABLE_CODE") // 迴圈只會成功返回或拋出明確停止原因。
        error("History management retry loop exited unexpectedly")
    }

    /**
     * 合併收據，不因重複查詢重複計算場次或 Replay bytes。
     *
     * @param receipt SQLite 已提交的封存及清理證據。
     * @param archived 已確認封存的累積集合。
     * @param pruned 已確認清理的累積集合。
     * @param samples 已量測 payload 的累積對照。
     */
    private fun recordReceipt(receipt: HistoryGenerationReceipt, archived: MutableSet<Uuid>, pruned: MutableSet<Uuid>, samples: MutableMap<Uuid, Long>) {
        receipt.replayBytes.forEach { (id, bytes) ->
            val matchId = Uuid.parse(id)
            archived += matchId
            samples[matchId] = bytes
        }
        receipt.pruned.forEach { pruned += Uuid.parse(it) }
    }

    /**
     * 驗證來源仍屬於開始時的存檔。
     *
     * @param session 開始時的 session。
     */
    private fun requireSession(session: Uuid) {
        if (!writer.isCurrentSession(session)) throw GenerationStopped(HistoryGenerationFailure.SESSION)
    }

    /**
     * 保留失敗分類與失敗場數，原始訊息不傳給玩家。
     *
     * @param failure 安全分類。
     */
    private fun markFailure(failure: HistoryGenerationFailure) {
        state.update { it?.copy(failure = failure, failed = it.failed + 1) }
    }

    /**
     * 具型別的安全停止，不從例外字串猜測原因。
     *
     * @property failure 停止分類。
     */
    private class GenerationStopped(val failure: HistoryGenerationFailure) : IllegalStateException("History generation stopped: $failure")

    private companion object {
        /** 單批場數上限。 */
        const val MAX_MATCHES: Int = 100

        /** 等待 busy 或容量背壓的重試間隔。 */
        val RETRY_INTERVAL = 25.milliseconds
    }

    /** [admit] 的結果。 */
    private sealed interface StartAdmission {
        /**
         * 不能開始。
         *
         * @property result 回報給要求者的原因。
         */
        data class Rejected(val result: HistoryGenerationStartResult) : StartAdmission

        /**
         * 可以繼續核對。
         *
         * @property session 目前的存檔 session。
         * @property staleJob 前一個 session 留下、還沒結束（包括已取消、仍在收尾）的批次；需要先在鎖外取消並等它結束。
         */
        data class Admitted(val session: Uuid, val staleJob: Job?) : StartAdmission
    }
}
