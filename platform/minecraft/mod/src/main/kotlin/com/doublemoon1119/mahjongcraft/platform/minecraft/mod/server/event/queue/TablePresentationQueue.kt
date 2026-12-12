package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.TimeUnit
import kotlin.concurrent.withLock
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * 一個世界的呈現佇列：所有呈現工作依加入順序在伺服器執行緒開始，由非同步喚醒驅動。
 *
 * - 一個佇列只開始一個 session；處置之後不再開始。
 * - 加入（[submit]）在佇列鎖內以準備交易驗證並提交；被拒絕的項目執行準備時登記的撤銷，被接受的項目恰好結算一次，
 *   只有世界被放棄時例外。
 * - 主執行緒呼叫 [submit] 也不在呼叫中執行本體；喚醒以 [PresentationServerThread.post] 貼出，tick 結束的備援抽取（[onTickEnd]）
 *   在貼出失敗或抽取被打斷時接續。
 * - 抽取一次最多處理開始時的排隊數量，每次只在鎖內取出隊首一個並同時認領。被打斷時尚未認領的項目都還在佇列中。
 * - 項目本體第一個動作確認佇列仍開放、項目未被要求取消；本體丟出的一般例外只記錄，項目照常結算。
 * - [Error] 與佇列本身的失敗（喚醒、派送、抽取、結算外層）走致命錯誤路徑：關閉佇列、記錄錯誤，在有界時間內退休，世界照常運作。
 * - 世界或共享呈現狀態的寫入一律在效果區段內，持有效果鎖。整個結算也持有效果鎖。處置以取得效果鎖作為序列化點：
 *   取得之後才推進到退休，所以返回後不會有寫入開始或仍在進行。
 * - 世界仍在運作時，伺服器執行緒的結算、致命退休與重擺修復只嘗試一次取得效果鎖，不等待：
 *   效果鎖被其他執行緒的效果區段佔用時留到之後的 tick 結束再試，伺服器的 tick 不會卡住。
 * - 處置者開始取得效果鎖之後，伺服器執行緒不再等待效果鎖：抽取、結算、致命退休與重擺修復都直接返回，效果區段不執行，
 *   未完成的結算交給處置者。已經在執行的效果區段要自己返回，處置才能繼續。
 * - 無法在 [fenceWait] 內取得效果鎖、取得前發生例外，或呼叫者自己已持有效果鎖時，以單一交易放棄這個世界的佇列：
 *   之後一切工作截止，未結算的項目隨世界的 scope 丟棄，呈現狀態也不清除。
 * - 退休的每一個單位各自隔離失敗：一個單位失敗不阻止後面的單位與狀態轉換。
 *   - 處置收集的 [Error] 在全部完成後丟給處置的呼叫者；
 *   - 世界仍在運作時的入口（tick 結束、致命退休期限）只記錄，不丟給伺服器的 tick。
 * - 只在 [startAdmitted] 為 true 時認領並啟動新的項目，例如世界凍結時不開始新的演出；結算照常。不准許時不重新貼出喚醒，
 *   由之後的 tick 結束備援抽取再試。停機時不准許開始的排隊項目不算待做的工作，關閉時直接結算。
 *
 * @param W 擷取的伺服器執行緒型別。
 * @property tickScheduler 演出的遊戲時間，session 派送器的協程延遲以它排程。
 * @property sessionState 處置與致命錯誤時清理的呈現狀態。
 * @property fenceWait 處置等待效果鎖的上限。
 * @property fatalSettleTimeout 致命錯誤後等待結算清空再退休的上限，以 [watchdogScheduler] 計算。
 * @property timeSource 計算 [fenceWait] 剩餘時間的時間來源。
 * @property effectLockWait 處置者在剩餘時間內等待效果鎖的方式。
 * @property watchdogScheduler 致命退休期限的排程，世界凍結時也要前進。
 * @property startAdmitted 現在是否准許開始新的項目。
 */
open class TablePresentationQueue<W : PresentationServerThread>(
    private val tickScheduler: PresentationTickScheduler,
    private val sessionState: TablePresentationSessionState<W>,
    private val fenceWait: Duration = FENCE_WAIT,
    private val fatalSettleTimeout: Duration = FATAL_SETTLE_TIMEOUT,
    private val timeSource: TimeSource = TimeSource.Monotonic,
    private val effectLockWait: PresentationEffectLockWait = PresentationEffectLockWait.Native,
    private val watchdogScheduler: PresentationTickScheduler = tickScheduler,
    private val startAdmitted: () -> Boolean = { true },
) : PresentationAdmissionHistory {
    /** 記錄拒絕、失敗與處置。 */
    private val logger = mahjongCraftLogger(TablePresentationQueue::class)

    /** 開始 session 與處置互斥的鎖。 */
    private val lifecycleLock = Any()

    /** 是否已處置。只在 [lifecycleLock] 內改變，只會由 false 變為 true。 */
    private var disposed = false

    /** 目前的 session。尚未開始或處置前從未開始時為 null。 */
    @Volatile
    private var current: PresentationQueueSession<W>? = null

    /** 曾經開始 session 時為 true。開始的 session 在關閉與處置之後仍保留。 */
    override fun hasOpened(): Boolean = current != null

    /**
     * [thread] 是否正在目前 session 的效果鎖前排隊。只是當下的估計，用於診斷與測試確認處置者已在鎖前等待。
     *
     * @param thread 要確認的執行緒。
     * @return 正在排隊時為 true；沒有 session 時為 false。
     */
    internal fun isQueuedForEffectLock(thread: Thread): Boolean = current?.effectLock?.hasQueuedThread(thread) ?: false

    /**
     * 開始這個佇列唯一的 session，擷取伺服器。
     *
     * - 已處置時不開始，只記錄。
     * - 與處置互斥：處置要嘛看到這個 session 並退休它，要嘛先發生而讓這次開始被略過。
     *
     * @param world 擷取的伺服器。
     * @throws IllegalStateException 已經開始過 session 時。
     */
    fun startSession(world: W) {
        synchronized(lifecycleLock) {
            check(current == null) { "The presentation queue already started its session" }
            if (disposed) {
                logger.warn("Ignored starting the presentation queue of server {} after it was disposed", world)
                return
            }
            val session = PresentationQueueSession(world)
            session.dispatcher = SessionMainDispatcher(session, tickScheduler) { failure -> onFatal(session, failure) }
            session.scope = CoroutineScope(
                context = session.rootJob + session.dispatcher + CoroutineExceptionHandler { _, failure -> onFatal(session, failure) },
            )
            current = session
        }
    }

    /**
     * 加入一個呈現項目。
     *
     * - [prepare] 在佇列鎖內驗證並準備提交，取得的資源以 [PresentationPreparation.onRollback] 登記撤銷；驗證失敗回傳 null。
     * - 項目沒有被接受時，每一個撤銷各自執行，一個撤銷失敗不影響其他撤銷。
     * - 回傳 null、準備或提交丟出 [Exception] 時記錄並拒絕。
     * - 準備、提交或撤銷丟出 [Error] 時，在佇列鎖外走致命錯誤路徑，再把它丟給呼叫端；第一個 [Error] 是主要原因，
     *   其他失敗附為 suppressed。
     * - 準備函式與提交在佇列鎖內執行，不能觸發處置，也不能進入效果區段。
     *
     * @param operation 診斷用的名稱。
     * @param prepare 準備函式。
     * @return 項目被接受時為 true。
     */
    fun submit(operation: String, prepare: (PresentationPreparation) -> PresentationAdmission<W>?): Boolean = submitDetailed(operation, prepare) == PresentationSubmission.ACCEPTED

    /**
     * 同 [submit]，另外分辨沒有被接受的原因。
     *
     * @param operation 診斷用的名稱。
     * @param prepare 準備函式。
     * @return 加入的結果。
     */
    fun submitDetailed(operation: String, prepare: (PresentationPreparation) -> PresentationAdmission<W>?): PresentationSubmission {
        val session = current
        if (session == null) {
            logger.debug("Rejected presentation work without a running queue session: {}", operation)
            return PresentationSubmission.CLOSED
        }
        val preparation = PresentationPreparation()
        var accepted = false
        var fatal: Throwable? = null
        val generation = session.lock.withLock {
            if (session.state != QueueState.Open || session.isCutOff()) {
                logger.debug("Rejected presentation work after the queue closed: {}", operation)
                return PresentationSubmission.CLOSED
            }
            var failure: Throwable? = null
            val admission = try {
                prepare(preparation)
            } catch (thrown: Throwable) {
                failure = thrown
                null
            }
            if (admission != null) {
                val entry = QueueEntry(operation, admission)
                session.entries.addLast(entry)
                try {
                    admission.publish()
                    accepted = true
                } catch (thrown: Throwable) {
                    session.entries.remove(entry)
                    failure = thrown
                }
            }
            if (accepted) return@withLock claimWakeLocked(session)
            val errors = ArrayList<Throwable>()
            if (failure is Exception) {
                logger.error("Rejected presentation work '{}' because preparing or publishing it failed", operation, failure)
            } else if (failure != null) {
                errors += failure
            }
            rollBack(operation, preparation, errors)
            fatal = combine(errors, secondary = failure)
            null
        }
        fatal?.let { failure ->
            onFatal(session, failure)
            throw failure
        }
        if (!accepted) return PresentationSubmission.REJECTED
        generation?.let { post(session, it) }
        return PresentationSubmission.ACCEPTED
    }

    /** 不再接受加入，放棄排隊中的項目並取消已認領的工作。已不是開放狀態時不做事。 */
    fun close() {
        val session = current ?: return
        val jobs = session.lock.withLock { closeLocked(session) }
        cancelOutsideLocks(jobs)
        wake(session)
    }

    /** 停機時等待佇列閒置：沒有已認領、待結算與結算中的項目，也沒有准許開始的排隊項目。 */
    suspend fun awaitIdle() {
        awaitCondition(claimedOnly = false)
    }

    /** 停機關閉之後等待已認領、待結算與結算中的項目清空。 */
    suspend fun awaitClaimedSettled() {
        awaitCondition(claimedOnly = true)
    }

    /**
     * 停機抽取的一輪：session 自己的主執行緒工作一批，再抽取一次項目與結算。只在擷取的伺服器執行緒呼叫。
     *
     * @return 這一輪執行的工作數。
     */
    fun drainForStop(): Int {
        val session = current ?: return 0
        if (!session.world.isCurrentThread) return 0
        return session.dispatcher.drainTasks() + drainEntry(session)
    }

    /**
     * 停機抽取是否有可做的工作：session 自己的主執行緒工作、排隊項目或結算。任何執行緒都可呼叫。
     *
     * @return 有工作時為 true。
     */
    fun hasStopWork(): Boolean {
        val session = current ?: return false
        return session.lock.withLock { (session.taskQueue.isNotEmpty() && !session.isCutOff()) || session.hasPendingWorkLocked() }
    }

    /**
     * 停機抽取現在能有進展的工作：session 自己的主執行緒工作、開放且准許開始時的排隊項目，以及效果鎖空著、處置者未到時的結算。
     * 停機抽取的等待用它決定是否醒來；結算在效果鎖被佔用時不算，避免反覆嘗試同一個取不到的鎖。任何執行緒都可呼叫。
     *
     * @return 有能進展的工作時為 true。
     */
    fun hasReadyStopWork(): Boolean {
        val session = current ?: return false
        val settlementsReady = !session.disposerArrived && !session.effectLock.isLocked
        return session.lock.withLock {
            if (session.isCutOff()) {
                false
            } else {
                session.taskQueue.isNotEmpty() ||
                    (session.state == QueueState.Open && session.entries.isNotEmpty() && startAdmitted()) ||
                    (settlementsReady && session.settlements.isNotEmpty())
            }
        }
    }

    /**
     * tick 結束的備援抽取、致命錯誤退休的觸發與重擺修復。事件的伺服器不是擷取的伺服器時不做事。
     *
     * @param isCaptured 判斷觸發事件的伺服器是否就是 session 擷取的伺服器。
     */
    fun onTickEnd(isCaptured: (W) -> Boolean) {
        val session = current ?: return
        if (!isCaptured(session.world) || !session.world.isCurrentThread) return
        session.dispatcher.drainTasks()
        drainEntry(session)
        val retireNow = session.lock.withLock {
            session.fatalPending &&
                session.disposal == QueueDisposal.Live &&
                session.state == QueueState.Closed &&
                (session.fatalDeadlinePassed || isSettledLocked(session))
        }
        if (retireNow) retireForFatal(session)
        if (session.disposal == QueueDisposal.FatalRetired) repairOnce(session)
    }

    /**
     * 世界仍在運作時的入口（tick 結束、致命退休期限）執行一段工作：任何失敗都只記錄，不丟給伺服器的 tick。
     *
     * @param name 診斷用的名稱。
     * @param action 工作。
     */
    private fun containLive(name: String, action: () -> Unit) {
        try {
            action()
        } catch (failure: Throwable) {
            logger.error("Presentation queue step '{}' failed while the world keeps running", name, failure)
        }
    }

    /**
     * 處置這個世界的佇列：退休佇列，[clearSession] 時清除呈現狀態，最後發布已處置。任何執行緒都可呼叫，冪等。
     *
     * - 之後不再開始 session。
     * - 從未開始 session 時，只有第一個處置者在 [clearSession] 時清除呈現狀態；清除與開始互斥，之後的處置者不再清除。
     * - 已處置或已放棄時立即返回。
     * - 以 [fenceWait] 為上限取得效果鎖；逾時、取得前發生例外或呼叫者自己已持有效果鎖時放棄（見類別說明）。
     * - 返回時，這個佇列不會再有效果區段開始，也沒有效果區段仍在進行，只有放棄時例外。
     *
     * @param clearSession 是否清除 session 的呈現狀態。
     */
    fun dispose(clearSession: Boolean) {
        val errors = ArrayList<Throwable>()
        val session = synchronized(lifecycleLock) {
            val first = !disposed
            disposed = true
            val started = current
            // 從未開始 session：第一個處置者決定是否清除，清除在鎖內完成，所以之後的處置者返回時清除已結束，也不會重複。
            if (started == null && first && clearSession) runClearUnits(errors) { true }
            started
        }
        if (session == null || session.disposal.isTerminal) {
            throwCollected(errors)
            return
        }
        if (!acquireExclusive(session, errors)) {
            throwCollected(errors)
            return
        }
        try {
            val proceed = session.lock.withLock { !session.disposal.isTerminal }
            if (proceed && retireQueue(session, fatal = false, errors = errors)) {
                if (clearSession) runClearUnits(errors) { admitCleanup(session, fatal = false) }
                session.lock.withLock { if (session.disposal != QueueDisposal.Abandoned) session.disposal = QueueDisposal.Disposed }
            }
        } finally {
            session.effectLock.unlock()
        }
        throwCollected(errors)
    }

    /**
     * 在佇列鎖內取得喚醒擁有權。
     *
     * @param session 所屬 session。
     * @return 取得的世代。已有貼出的喚醒、已截止或沒有待辦時為 null。
     */
    private fun claimWakeLocked(session: PresentationQueueSession<W>): Long? {
        if (session.postedGeneration != null || !session.hasPendingWorkLocked()) return null
        return (++session.wakeGeneration).also { session.postedGeneration = it }
    }

    /**
     * 需要時取得喚醒擁有權並貼出。
     *
     * @param session 所屬 session。
     */
    private fun wake(session: PresentationQueueSession<W>) {
        session.lock.withLock { claimWakeLocked(session) }?.let { post(session, it) }
    }

    /**
     * 貼出一次抽取。貼出失敗時，仍擁有這個世代的喚醒就走致命錯誤路徑，否則只記錄。
     *
     * @param session 所屬 session。
     * @param generation 擁有的喚醒世代。
     */
    private fun post(session: PresentationQueueSession<W>, generation: Long) {
        try {
            session.world.post { drainPosted(session, generation) }
        } catch (failure: Throwable) {
            val owned = session.lock.withLock {
                if (session.state != QueueState.Open || session.isCutOff() || session.postedGeneration != generation) {
                    false
                } else {
                    session.postedGeneration = null
                    true
                }
            }
            if (owned) {
                onFatal(session, failure)
            } else {
                logger.warn("A stale presentation wake could not be posted", failure)
            }
        }
    }

    /**
     * 貼出的抽取。喚醒世代已不屬於它時不做事。
     *
     * @param session 貼出時的 session。
     * @param generation 貼出時擁有的世代。
     */
    private fun drainPosted(session: PresentationQueueSession<W>, generation: Long) {
        val owns = session.lock.withLock {
            if (session.postedGeneration != generation) {
                false
            } else {
                session.postedGeneration = null
                true
            }
        }
        if (owns) drainEntry(session)
    }

    /**
     * 貼出、tick 結束與停機三種抽取共用的入口。截止後直接返回；抽取外層的失敗走致命錯誤路徑。
     *
     * @param session 所屬 session。
     * @return 執行的項目與結算數。
     */
    private fun drainEntry(session: PresentationQueueSession<W>): Int {
        if (session.isCutOff()) return 0
        return try {
            drainBatch(session)
        } catch (failure: Throwable) {
            onFatal(session, failure)
            0
        }
    }

    /**
     * 執行已到的結算，再認領並啟動開始時已在佇列的項目，最後需要時重新貼出喚醒。只在擷取的伺服器執行緒執行。
     *
     * @param session 所屬 session。
     * @return 執行的項目與結算數。
     */
    private fun drainBatch(session: PresentationQueueSession<W>): Int {
        var executed = 0
        var contended = false
        val admitted = startAdmitted()
        var primary: Throwable? = null
        try {
            executed += runSettlements(session).also { contended = contended || it.contended }.settled
            val count = if (admitted) session.lock.withLock { session.entries.size } else 0
            repeat(count) {
                val claim = claimNext(session) ?: return@repeat
                executed++
                when (claim) {
                    is Claim.Started -> claim.job.start()
                    is Claim.LaunchFailed -> {
                        enqueueSettlement(session, claim.entry)
                        if (claim.failure is Error) throw claim.failure
                        logger.error("Could not start presentation work '{}'", claim.entry.operation, claim.failure)
                    }
                }
            }
            executed += runSettlements(session).also { contended = contended || it.contended }.settled
        } catch (failure: Throwable) {
            primary = failure
            throw failure
        } finally {
            // 效果鎖被佔用、或不准許開始新項目時不立即重新貼出，避免在同一個 tick 內反覆嘗試；由之後的 tick 結束再試。
            if (!contended && admitted) wake(session)
            val errors = ArrayList<Throwable>()
            notifyIdleWaiters(session, errors)
            val first = primary
            if (first == null) {
                throwCollected(errors)
            } else {
                errors.forEach { other -> if (other !== first) first.addSuppressed(other) }
            }
        }
        return executed
    }

    /**
     * 在佇列鎖內取出隊首一個項目、認領它並建立尚未啟動的 job。
     *
     * @param session 所屬 session。
     * @return 認領結果。已截止、已關閉或佇列為空時為 null。
     */
    private fun claimNext(session: PresentationQueueSession<W>): Claim<W>? = session.lock.withLock {
        if (session.state != QueueState.Open || session.isCutOff()) return null
        val entry = session.entries.removeFirstOrNull() ?: return null
        entry.state = EntryState.Claimed
        session.claimed += entry
        try {
            entry.admission.onClaim()
            val job = session.scope.launch(start = CoroutineStart.LAZY) { runBody(session, entry) }
            entry.job = job
            job.invokeOnCompletion { enqueueSettlement(session, entry) }
            Claim.Started(job)
        } catch (failure: Throwable) {
            Claim.LaunchFailed(entry, failure)
        }
    }

    /**
     * 項目的本體：先確認佇列仍允許執行，再執行本體。一般例外只記錄。
     *
     * @param session 所屬 session。
     * @param entry 項目。
     */
    private suspend fun runBody(session: PresentationQueueSession<W>, entry: QueueEntry<W>) {
        enterBody(session, entry)
        try {
            entry.admission.body(EntryContext(session, entry.operation))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logger.error("Presentation work '{}' failed", entry.operation, failure)
        }
    }

    /**
     * 進入本體的許可：佇列開放且未截止、項目已認領且未被要求取消。不符就丟出取消。
     *
     * @param session 所屬 session。
     * @param entry 項目。
     */
    private fun enterBody(session: PresentationQueueSession<W>, entry: QueueEntry<W>) {
        val allowed = session.lock.withLock {
            session.state == QueueState.Open && !session.isCutOff() && entry.state == EntryState.Claimed && !entry.cancelRequested
        }
        if (!allowed) throw CancellationException("Presentation work '${entry.operation}' was closed before it started")
    }

    /**
     * job 完成回呼：把項目登記為待結算，不執行任何結算動作。任何執行緒都可能呼叫。
     *
     * @param session 所屬 session。
     * @param entry 項目。
     */
    private fun enqueueSettlement(session: PresentationQueueSession<W>, entry: QueueEntry<W>) {
        val generation = session.lock.withLock {
            val drop = entry.state == EntryState.Settling ||
                entry.state == EntryState.Settled ||
                session.disposal == QueueDisposal.Abandoned ||
                (session.isCutOff() && session.retireCollected)
            if (drop) return
            if (entry !in session.settlements) session.settlements.addLast(entry)
            claimWakeLocked(session)
        }
        generation?.let { post(session, it) }
    }

    /**
     * 逐一執行待結算的項目。每次持有效果鎖，在佇列鎖內同時取出並取得結算擁有權。
     *
     * - 沒有待結算的項目時不取得效果鎖。
     * - 效果鎖被佔用或處置者已開始取得效果鎖時不等待，直接返回，剩下的項目留在待結算中。
     *
     * @param session 所屬 session。
     * @return 結算的項目數，以及是否因效果鎖被佔用而停下。
     */
    private fun runSettlements(session: PresentationQueueSession<W>): SettlementRun {
        var settled = 0
        while (true) {
            val pending = session.lock.withLock { !session.isCutOff() && session.settlements.isNotEmpty() }
            if (!pending) return SettlementRun(settled, contended = false)
            if (!tryLockOnServer(session)) return SettlementRun(settled, contended = true)
            try {
                val entry = session.lock.withLock { takeSettlementLocked(session) } ?: return SettlementRun(settled, contended = false)
                executeSettlement(session, entry, includeWorld = true)
                settled++
            } finally {
                session.effectLock.unlock()
            }
        }
    }

    /**
     * 在佇列鎖內取出下一個可結算的項目並轉為結算中。已截止或沒有可結算的項目時為 null。
     *
     * @param session 所屬 session。
     * @return 取得結算擁有權的項目。
     */
    private fun takeSettlementLocked(session: PresentationQueueSession<W>): QueueEntry<W>? {
        if (session.isCutOff()) return null
        while (true) {
            val entry = session.settlements.removeFirstOrNull() ?: return null
            if (entry.state == EntryState.Queued || entry.state == EntryState.Claimed) {
                entry.state = EntryState.Settling
                session.settling++
                return entry
            }
        }
    }

    /**
     * 退休執行者結算一個收集到的項目。退休執行者已持有效果鎖，截止後仍結算；世界動作只在擷取的伺服器執行緒執行。
     *
     * @param session 所屬 session。
     * @param entry 項目。
     */
    private fun settleOnRetirement(session: PresentationQueueSession<W>, entry: QueueEntry<W>) {
        val owns = session.lock.withLock {
            val ownable = entry.state == EntryState.Queued || entry.state == EntryState.Claimed
            if (ownable) {
                entry.state = EntryState.Settling
                session.settling++
                session.settlements.remove(entry)
            }
            ownable
        }
        if (owns) executeSettlement(session, entry, includeWorld = session.world.isCurrentThread)
    }

    /**
     * 執行一個已取得結算擁有權的項目的結算動作，完成後轉為已結算。每個動作隔離失敗並各自記錄；
     * 第一個 [Error] 在全部動作後丟出，其他 [Error] 附為 suppressed。
     *
     * @param session 所屬 session。
     * @param entry 項目。
     * @param includeWorld 是否執行 [PresentationSettlementAction.worldAffine] 的動作。
     */
    private fun executeSettlement(session: PresentationQueueSession<W>, entry: QueueEntry<W>, includeWorld: Boolean) {
        var error: Error? = null
        try {
            entry.admission.settlement.forEach { action ->
                if (action.worldAffine && !includeWorld) return@forEach
                try {
                    action.action()
                } catch (failure: Error) {
                    logger.error("Settling presentation work '{}' failed at '{}'", entry.operation, action.name, failure)
                    error?.let { first -> if (first !== failure) first.addSuppressed(failure) } ?: run { error = failure }
                } catch (failure: Exception) {
                    logger.error("Settling presentation work '{}' failed at '{}'", entry.operation, action.name, failure)
                }
            }
        } finally {
            session.lock.withLock {
                entry.state = EntryState.Settled
                session.claimed -= entry
                session.settling--
            }
        }
        error?.let { throw it }
    }

    /**
     * 關閉的單一交易：開放改為關閉，排隊中的項目移入結算，收集已認領的 job。已不是開放時不做事。在佇列鎖內呼叫。
     *
     * @param session 所屬 session。
     * @return 要在鎖外取消的 job。
     */
    private fun closeLocked(session: PresentationQueueSession<W>): List<Job> {
        if (session.state != QueueState.Open) return emptyList()
        session.state = QueueState.Closed
        while (true) {
            val entry = session.entries.removeFirstOrNull() ?: break
            session.settlements.addLast(entry)
        }
        return session.claimed.mapNotNull { entry ->
            entry.cancelRequested = true
            entry.job
        }
    }

    /**
     * 在不持有佇列鎖時取消 job。取消處理器只解除掛起登記。
     *
     * @param jobs 要取消的 job。
     */
    private fun cancelOutsideLocks(jobs: List<Job>) {
        jobs.forEach { job -> runIsolated("cancel presentation work") { job.cancel() } }
    }

    /**
     * 致命錯誤：關閉佇列、記錄錯誤，並排定有界的退休。任何執行緒都可呼叫。
     *
     * @param session 所屬 session。
     * @param failure 失敗。
     */
    private fun onFatal(session: PresentationQueueSession<W>, failure: Throwable) {
        logger.error("The presentation queue of server {} failed; presentations stop until the world is reopened", session.world, failure)
        val jobs = session.lock.withLock { closeLocked(session) }
        cancelOutsideLocks(jobs)
        val record = session.lock.withLock {
            if (session.fatalPending || session.disposal != QueueDisposal.Live || session.state >= QueueState.Retiring) return@withLock null
            session.fatalPending = true
            TimerRecord().also { session.fatalDeadline = it }
        }
        if (record != null) scheduleFatalDeadline(session, record)
        wake(session)
    }

    /**
     * 以 [watchdogScheduler] 排定致命退休的期限，沿用計時記錄的協定。期限到時，或無法排定時，之後的 tick 結束不等結算清空就退休。
     *
     * @param session 所屬 session。
     * @param record 期限的計時記錄。
     */
    private fun scheduleFatalDeadline(session: PresentationQueueSession<W>, record: TimerRecord) {
        val handle = try {
            watchdogScheduler.scheduleAfter(fatalSettleTimeout) {
                val due = session.lock.withLock {
                    if (record.state != TimerState.Pending) {
                        false
                    } else {
                        record.state = TimerState.Fired
                        record.handle = null
                        // 先記下期限已到：這次取不到效果鎖時，之後的 tick 結束不等結算清空就重試。
                        session.fatalDeadlinePassed = true
                        true
                    }
                }
                if (due) retireForFatal(session)
            }
        } catch (failure: Throwable) {
            logger.error("Could not schedule the presentation retirement deadline; the next tick end retires the queue", failure)
            session.lock.withLock {
                record.state = TimerState.Disposed
                session.fatalDeadlinePassed = true
            }
            return
        }
        val disposeNow = session.lock.withLock {
            when (record.state) {
                TimerState.Pending -> {
                    record.handle = handle
                    false
                }
                TimerState.Disposed -> true
                TimerState.Fired -> false
            }
        }
        if (disposeNow) handle.dispose()
    }

    /**
     * 致命錯誤後在伺服器執行緒退休：在佇列鎖內一次決定是否開始，再退休、拆除，最後授予重擺修復。
     *
     * - 只嘗試一次取得效果鎖：效果鎖被佔用時不退休，之後的 tick 結束再試；處置者已開始取得效果鎖時交給處置者。
     *   效果鎖一直被佔用時，佇列維持關閉、不再開始新工作，直到佔用的效果區段返回或世界被處置（處置逾時就放棄）。
     * - 由 tick 結束與期限的回呼呼叫，世界仍在運作：任何失敗都只記錄，不丟給伺服器的 tick。
     *
     * @param session 所屬 session。
     */
    private fun retireForFatal(session: PresentationQueueSession<W>) {
        containLive("retire after a fatal failure") { retireForFatalOnServer(session) }
    }

    /**
     * [retireForFatal] 的本體。全部單位與狀態轉換完成後才丟出收集到的 [Error]。
     *
     * @param session 所屬 session。
     */
    private fun retireForFatalOnServer(session: PresentationQueueSession<W>) {
        if (!session.world.isCurrentThread || !tryLockOnServer(session)) return
        val errors = ArrayList<Throwable>()
        try {
            if (retireQueue(session, fatal = true, errors = errors)) {
                for ((name, unit) in teardownUnits(errors)) {
                    if (!admitCleanup(session, fatal = true)) break
                    runRetirementUnit(name, errors, unit)
                }
                session.lock.withLock { if (session.disposal == QueueDisposal.Live) session.disposal = QueueDisposal.FatalRetired }
            }
        } finally {
            session.effectLock.unlock()
        }
        throwCollected(errors)
    }

    /**
     * 取得致命退休的拆除單位。失敗時記錄並回傳空清單，[Error] 另外收集。
     *
     * @param errors 收集 [Error] 的清單。
     * @return 拆除單位。
     */
    private fun teardownUnits(errors: MutableList<Throwable>): List<Pair<String, () -> Unit>> = try {
        sessionState.fatalTeardown()
    } catch (failure: Exception) {
        logger.error("Could not list the presentation teardown", failure)
        emptyList()
    } catch (failure: Throwable) {
        logger.error("Could not list the presentation teardown", failure)
        errors += failure
        emptyList()
    }

    /**
     * 逐一執行清除 session 呈現狀態的單位，各自隔離失敗；取得單位清單失敗時記錄，[Error] 另外收集。
     * 每個單位開始前確認准入，不准入時剩下的單位都不執行。
     *
     * @param errors 收集 [Error] 的清單。
     * @param admit 單位開始前的准入。
     */
    private fun runClearUnits(errors: MutableList<Throwable>, admit: () -> Boolean) {
        val units = try {
            sessionState.clearSession()
        } catch (failure: Exception) {
            logger.error("Could not list the presentation session clear", failure)
            emptyList()
        } catch (failure: Throwable) {
            logger.error("Could not list the presentation session clear", failure)
            errors += failure
            emptyList()
        }
        for ((name, unit) in units) {
            if (!admit()) break
            runRetirementUnit(name, errors, unit)
        }
    }

    /**
     * 重擺修復：仍允許修復且有欠債時，在效果區段內重試一次。效果鎖被佔用或處置者已開始取得效果鎖時不修復，之後的 tick 結束再試。
     *
     * @param session 所屬 session。
     */
    private fun repairOnce(session: PresentationQueueSession<W>) {
        var owed = false
        containLive("check the table prop repair debt") { owed = sessionState.hasRepairDebt() }
        if (!owed || !tryLockOnServer(session)) return
        try {
            if (session.disposal != QueueDisposal.FatalRetired) return
            containLive("repair table props") { sessionState.repair(session.world) }
        } finally {
            session.effectLock.unlock()
        }
    }

    /**
     * 佇列退休：推進到退休中、收集未結算的項目與計時、取消工作，再逐一准入並結算。最後一定改為已退休。持有效果鎖時呼叫。
     *
     * - 一般處置：已在退休中以後就略過佇列退休；沒有被放棄時回傳 true 讓呼叫端繼續。
     * - 致命退休：在推進的同一個佇列鎖交易內決定是否開始，只有世界運作中且佇列已關閉時才開始。
     * - 每個單位各自隔離失敗，[Error] 收集在 [errors]。准入被拒（世界已被放棄）時，剩下的項目不結算。
     *
     * @param session 所屬 session。
     * @param fatal 是否為致命退休。
     * @param errors 收集 [Error] 的清單。
     * @return 呼叫端可以繼續時為 true：沒有被拒絕開始，准入也沒有被拒。
     */
    private fun retireQueue(session: PresentationQueueSession<W>, fatal: Boolean, errors: MutableList<Throwable>): Boolean {
        val collected = session.lock.withLock {
            if (fatal) {
                if (session.disposal != QueueDisposal.Live || session.state != QueueState.Closed) return false
            } else if (session.state >= QueueState.Retiring) {
                return session.disposal != QueueDisposal.Abandoned
            }
            session.state = QueueState.Retiring
            session.postedGeneration = null
            session.retireCollected = true
            val pending = LinkedHashSet<QueueEntry<W>>()
            pending += session.entries
            pending += session.claimed
            pending += session.settlements
            session.entries.clear()
            session.settlements.clear()
            pending.forEach { it.cancelRequested = true }
            Collected(
                entries = pending.filter { it.state == EntryState.Queued || it.state == EntryState.Claimed },
                handles = detachTimersLocked(session),
            )
        }
        var admitted = true
        try {
            runRetirementUnit("cancel presentation queue", errors) { session.rootJob.cancel() }
            collected.entries.forEach { entry ->
                entry.job?.let { job -> runRetirementUnit("cancel ${entry.operation}", errors) { job.cancel() } }
            }
            collected.handles.forEach { handle -> runRetirementUnit("dispose presentation timer", errors) { handle.dispose() } }
            for (entry in collected.entries) {
                if (!admitCleanup(session, fatal)) {
                    admitted = false
                    break
                }
                runRetirementUnit("settle ${entry.operation} on retirement", errors) { settleOnRetirement(session, entry) }
            }
        } finally {
            session.lock.withLock { session.state = QueueState.Retired }
            notifyIdleWaiters(session, errors)
        }
        return admitted
    }

    /**
     * 在佇列鎖內把所有待執行的計時記錄改為已處置、清空工作佇列，取出已寫入的把手。
     *
     * @param session 所屬 session。
     * @return 要在鎖外處置的把手。
     */
    private fun detachTimersLocked(session: PresentationQueueSession<W>): List<DisposableHandle> {
        val records = session.timers.toList() + listOfNotNull(session.fatalDeadline)
        session.timers.clear()
        session.fatalDeadline = null
        session.taskQueue.clear()
        return records.mapNotNull { record ->
            if (record.state == TimerState.Pending) record.state = TimerState.Disposed
            record.handle.also { record.handle = null }
        }
    }

    /**
     * 清理單位的准入：世界已被放棄時拒絕；致命退休另外在已處置時拒絕。
     *
     * @param session 所屬 session。
     * @param fatal 是否為致命退休的單位。
     * @return 准入時為 true。
     */
    private fun admitCleanup(session: PresentationQueueSession<W>, fatal: Boolean): Boolean = session.lock.withLock {
        when (session.disposal) {
            QueueDisposal.Abandoned -> false
            QueueDisposal.Disposed -> !fatal
            else -> true
        }
    }

    /**
     * 處置者有界地取得效果鎖。無法獨佔時放棄並回傳 false。開始前先標記處置者已到，伺服器執行緒之後不再等待效果鎖。
     *
     * 以 [effectLockWait] 等到 [fenceWait] 的剩餘時間為止。等待被中斷時記下中斷，依 [timeSource] 重新計算剩餘時間再等。
     *
     * @param session 所屬 session。
     * @param errors 收集放棄時 [Error] 的清單。
     * @return 取得效果鎖時為 true。
     */
    private fun acquireExclusive(session: PresentationQueueSession<W>, errors: MutableList<Throwable>): Boolean {
        session.disposerArrived = true
        if (session.effectLock.isHeldByCurrentThread) {
            abandon(session, "the caller is inside a presentation effect", errors)
            return false
        }
        var interrupted = false
        val deadline = timeSource.markNow() + fenceWait
        try {
            while (true) {
                val remaining = (-deadline.elapsedNow()).coerceAtLeast(Duration.ZERO)
                try {
                    if (effectLockWait.tryLock(session.effectLock, remaining)) return true
                    abandon(session, "presentation work did not finish within $fenceWait", errors)
                    return false
                } catch (_: InterruptedException) {
                    interrupted = true
                }
            }
        } catch (failure: Throwable) {
            abandon(session, "acquiring the presentation effect lock failed: $failure", errors)
            return false
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    /**
     * 伺服器執行緒取得效果鎖。處置者已開始取得效果鎖時不等待，回傳 false，未完成的工作交給處置者；取得之後再確認一次，
     * 處置者在等待期間到達時釋放並回傳 false。中斷狀態保留。
     *
     * @param session 所屬 session。
     * @return 取得效果鎖時為 true。
     */
    private fun lockOnServer(session: PresentationQueueSession<W>): Boolean {
        var interrupted = false
        try {
            while (true) {
                if (session.disposerArrived) return false
                try {
                    if (session.effectLock.tryLock(SERVER_LOCK_POLL.inWholeNanoseconds, TimeUnit.NANOSECONDS)) {
                        // 等待期間處置者可能已到：讓給處置者。
                        if (!session.disposerArrived) return true
                        session.effectLock.unlock()
                        return false
                    }
                } catch (_: InterruptedException) {
                    interrupted = true
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    /**
     * 伺服器執行緒在世界仍運作時嘗試一次取得效果鎖，不等待。效果鎖被佔用或處置者已開始取得效果鎖時回傳 false；
     * 取得之後處置者已到時釋放並回傳 false。
     *
     * @param session 所屬 session。
     * @return 取得效果鎖時為 true。
     */
    private fun tryLockOnServer(session: PresentationQueueSession<W>): Boolean {
        if (session.disposerArrived || !session.effectLock.tryLock()) return false
        if (!session.disposerArrived) return true
        session.effectLock.unlock()
        return false
    }

    /**
     * 以單一佇列鎖交易放棄：轉為已放棄並分離計時與工作佇列。已是終態時不做事。
     * 之後的取消與計時處置各自隔離失敗，最後一定恢復等待者。
     *
     * @param session 所屬 session。
     * @param reason 寫入錯誤記錄的原因。
     * @param errors 收集 [Error] 的清單。
     */
    private fun abandon(session: PresentationQueueSession<W>, reason: String, errors: MutableList<Throwable>) {
        val handles = session.lock.withLock {
            if (session.disposal.isTerminal) return
            session.disposal = QueueDisposal.Abandoned
            detachTimersLocked(session)
        }
        logger.error("Abandoned the presentation queue of server {} because {}", session.world, reason)
        try {
            runRetirementUnit("cancel presentation queue", errors) { session.rootJob.cancel() }
            handles.forEach { handle -> runRetirementUnit("dispose presentation timer", errors) { handle.dispose() } }
        } finally {
            notifyIdleWaiters(session, errors)
        }
    }

    /**
     * 掛起直到佇列達到條件，或 session 已截止。沒有 session 時立即返回。
     *
     * @param claimedOnly 只等已認領、待結算與結算中的項目清空。
     */
    private suspend fun awaitCondition(claimedOnly: Boolean) {
        val session = current ?: return
        if (session.lock.withLock { reached(session, claimedOnly) }) return
        suspendCancellableCoroutine { continuation ->
            val waiter = IdleWaiter(claimedOnly) { continuation.resume(Unit) }
            val immediate = session.lock.withLock {
                if (reached(session, claimedOnly)) {
                    true
                } else {
                    session.idleWaiters += waiter
                    false
                }
            }
            if (immediate) {
                continuation.resume(Unit)
            } else {
                continuation.invokeOnCancellation { session.lock.withLock { session.idleWaiters -= waiter } }
            }
        }
    }

    /**
     * 恢復已達到條件的等待者。在鎖外逐一恢復，各自隔離失敗：失敗只記錄，[Error] 收集在 [errors]，後面的等待者照常恢復。
     *
     * @param session 所屬 session。
     * @param errors 收集 [Error] 的清單。
     */
    private fun notifyIdleWaiters(session: PresentationQueueSession<W>, errors: MutableList<Throwable>) {
        val ready = session.lock.withLock {
            val ready = session.idleWaiters.filter { reached(session, it.claimedOnly) }
            session.idleWaiters -= ready.toSet()
            ready
        }
        ready.forEach { waiter -> runRetirementUnit("resume an idle waiter", errors) { waiter.resume() } }
    }

    /**
     * 等待條件是否成立。在佇列鎖內呼叫。
     *
     * @param session 所屬 session。
     * @param claimedOnly 只看已認領、待結算與結算中的項目。
     * @return 成立時為 true。
     */
    private fun reached(session: PresentationQueueSession<W>, claimedOnly: Boolean): Boolean {
        if (session.isCutOff()) return true
        return isSettledLocked(session) && (claimedOnly || session.entries.isEmpty() || !startAdmitted())
    }

    /**
     * 沒有已認領、待結算與結算中的項目。在佇列鎖內呼叫。
     *
     * @param session 所屬 session。
     * @return 都清空時為 true。
     */
    private fun isSettledLocked(session: PresentationQueueSession<W>): Boolean = session.claimed.isEmpty() && session.settlements.isEmpty() && session.settling == 0

    /**
     * 執行準備交易登記的每一個撤銷，各自隔離失敗；[Error] 收集在 [errors]。
     *
     * @param operation 項目名稱。
     * @param preparation 準備交易。
     * @param errors 收集 [Error] 的清單。
     */
    private fun rollBack(operation: String, preparation: PresentationPreparation, errors: MutableList<Throwable>) {
        preparation.takeRollbacks().forEach { (name, action) -> runRetirementUnit("roll back '$name' of $operation", errors, action) }
    }

    /**
     * 合併收集到的失敗：第一個是主要原因，其他附為 suppressed；[secondary] 不是主要原因時也附上。
     *
     * @param errors 收集到的失敗。
     * @param secondary 另外要附上的失敗。
     * @return 主要原因。沒有失敗時為 null。
     */
    private fun combine(errors: List<Throwable>, secondary: Throwable?): Throwable? {
        val first = errors.firstOrNull() ?: return null
        (errors.drop(1) + listOfNotNull(secondary)).forEach { other -> if (other !== first) first.addSuppressed(other) }
        return first
    }

    /**
     * 執行一個動作，例外只記錄；[Error] 照常丟出。
     *
     * @param name 診斷用的名稱。
     * @param action 動作。
     */
    private fun runIsolated(name: String, action: () -> Unit) {
        try {
            action()
        } catch (failure: Exception) {
            logger.error("Presentation queue step '{}' failed", name, failure)
        }
    }

    /**
     * 執行一個退休單位：任何失敗都記錄，[Error] 另外收集，之後的單位照常執行。
     *
     * @param name 診斷用的名稱。
     * @param errors 收集 [Error] 的清單。
     * @param action 動作。
     */
    private fun runRetirementUnit(name: String, errors: MutableList<Throwable>, action: () -> Unit) {
        try {
            action()
        } catch (failure: Exception) {
            logger.error("Presentation queue retirement step '{}' failed", name, failure)
        } catch (failure: Throwable) {
            logger.error("Presentation queue retirement step '{}' failed", name, failure)
            errors += failure
        }
    }

    /**
     * 丟出收集到的第一個失敗，其餘附為 suppressed。沒有失敗時不做事。
     *
     * @param errors 收集到的失敗。
     */
    private fun throwCollected(errors: List<Throwable>) {
        combine(errors, secondary = null)?.let { throw it }
    }

    /**
     * 項目本體的環境。
     *
     * @property session 所屬 session。
     */
    private inner class EntryContext(
        private val session: PresentationQueueSession<W>,
        override val operation: String,
    ) : PresentationEntryContext<W> {
        override val world: W get() = session.world

        override fun effect(condition: () -> Boolean, block: () -> Unit): Boolean = withEffectLock {
            val admits = { session.lock.withLock { session.state == QueueState.Open && !session.isCutOff() } }
            if (admits() && condition() && admits()) {
                block()
                true
            } else {
                false
            }
        }

        override fun cleanup(condition: () -> Boolean, block: () -> Unit): Boolean {
            check(session.world.isCurrentThread) { "Presentation cleanup runs on the server thread" }
            return withEffectLock {
                val admits = { session.lock.withLock { session.state <= QueueState.Closed && !session.isCutOff() } }
                if (admits() && condition() && admits()) {
                    block()
                    true
                } else {
                    false
                }
            }
        }

        /**
         * 持有效果鎖執行。在伺服器執行緒且處置者已開始取得效果鎖時不執行，回傳 false。
         *
         * @param block 執行內容。
         * @return 執行結果。
         */
        private inline fun withEffectLock(block: () -> Boolean): Boolean {
            if (session.world.isCurrentThread) {
                if (!lockOnServer(session)) return false
            } else {
                session.effectLock.lock()
            }
            try {
                return block()
            } finally {
                session.effectLock.unlock()
            }
        }
    }

    /**
     * 一次認領的結果。
     *
     * @param W 擷取的伺服器執行緒型別。
     */
    private sealed interface Claim<W : PresentationServerThread> {
        /**
         * 已認領並建立 job。
         *
         * @property job 尚未啟動的 job。
         */
        class Started<W : PresentationServerThread>(val job: Job) : Claim<W>

        /**
         * 已認領但建立 job 失敗。
         *
         * @property entry 項目。
         * @property failure 失敗。
         */
        class LaunchFailed<W : PresentationServerThread>(val entry: QueueEntry<W>, val failure: Throwable) : Claim<W>
    }

    /**
     * 退休收集的項目與計時把手。
     *
     * @property entries 尚未結算的項目。
     * @property handles 要處置的計時把手。
     */
    private class Collected<W : PresentationServerThread>(
        val entries: List<QueueEntry<W>>,
        val handles: List<DisposableHandle>,
    )

    /**
     * 一次結算的結果。
     *
     * @property settled 結算的項目數。
     * @property contended 是否因效果鎖被佔用而停下。
     */
    private class SettlementRun(val settled: Int, val contended: Boolean)

    /** 佇列的時限所在的伴生物件。 */
    companion object {
        /** 處置等待效果鎖的上限。 */
        val FENCE_WAIT: Duration = 30.seconds

        /** 致命錯誤後等待結算清空再退休的上限。 */
        val FATAL_SETTLE_TIMEOUT: Duration = 10.seconds

        /** 伺服器執行緒等待效果鎖時，每次確認處置者是否已到的間隔。 */
        private val SERVER_LOCK_POLL: Duration = 1.milliseconds
    }
}
