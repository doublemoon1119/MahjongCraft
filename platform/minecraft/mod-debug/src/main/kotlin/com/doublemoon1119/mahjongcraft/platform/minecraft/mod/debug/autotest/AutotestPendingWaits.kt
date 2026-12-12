package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Path
import java.time.Clock
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 一項還在進行的等待，寫進等待紀錄。
 *
 * @property id 這一段中這項等待的編號。
 * @property owner 哪一邊在等，`client` 或 `server`。
 * @property step 所屬步驟的識別碼。
 * @property operation 在等什麼。
 * @property startedGameTime 開始等待時的世界遊戲時間。不在世界中時為 null。
 * @property startedAt 開始等待的時間，ISO 8601 格式。只供人查看。
 * @property observation 最後一次檢查看到的情況。還沒檢查過時為 null。
 * @property observedGameTime 最後一次檢查時的世界遊戲時間。還沒檢查過或不在世界中時為 null。
 */
@Serializable
internal data class AutotestPendingWait(
    val id: Long,
    val owner: String,
    val step: String,
    val operation: String,
    val startedGameTime: Long?,
    val startedAt: String,
    val observation: String?,
    val observedGameTime: Long?,
)

/**
 * 一段遊戲執行在某個版本的等待紀錄。
 *
 * @property runId 所屬的那一輪的識別碼。
 * @property target 測試的模組名稱。
 * @property phase 哪一段。
 * @property revision 內容的版本，每次改變加一。
 * @property updatedAt 取得這份內容的時間，ISO 8601 格式。
 * @property failedWrites 這一段之前寫出失敗的次數。
 * @property waits 還在進行的等待，依開始順序。
 */
@Serializable
internal data class AutotestPendingWaitRecord(
    val runId: String,
    val target: String,
    val phase: String,
    val revision: Long,
    val updatedAt: String,
    val failedWrites: Long,
    val waits: List<AutotestPendingWait>,
)

/**
 * 一段遊戲執行中還在進行的等待。測試卡住時，CI 的收集程式從最後寫出的紀錄看出卡在哪一項等待、最後看到什麼。
 *
 * - 等待開始時 [register]，結束時關閉取得的登記；檢查時以 [Registration.observe] 一次換掉看到的情況與當時的遊戲時間。
 *   登記、更新、移除與取得整份內容都在同一把鎖內完成，鎖內只改記憶體。
 * - [start] 之後，一項背景工作在第一次執行時就嘗試寫出，不先等待。之後每次嘗試結束再隔 [PUBLISH_INTERVAL] 嘗試。內容的版本比最後成功
 *   寫出的新時才寫出。預設在 [Dispatchers.IO] 上執行，不在遊戲刻或繪製的執行緒上寫檔：
 *   - 寫出期間內容又改變時，新的版本留到下一輪寫出。
 *   - 寫出失敗時保留上一份檔案，只記錄並計次，下一輪重試；次數記在之後成功寫出的紀錄中。不影響任何檢查。
 *   - 最後一項等待移除後寫出空的清單。
 * - [stop] 停止背景寫出，內容有改變時嘗試最後寫出一次（可能放棄或失敗，見 [stop]），之後不再寫出。背景工作在取得寫出的鎖之後才確認
 *   是否已被停止，所以排在其他寫出之後的那一輪不會在停止之後才寫出。
 * - 背景寫出的間隔依 [publisherDispatcher] 的時間計，預設是實際時間。停止時的等待以實際時間計。兩者只決定紀錄多新與停止最多等多久，
 *   不決定任何檢查的結果。
 * - 沒有紀錄檔（不經過 Gradle 執行）時只保存在記憶體。
 *
 * @property runId 所屬的那一輪的識別碼。
 * @property target 測試的模組名稱。
 * @property phase 哪一段。
 * @property clock 紀錄時間的時鐘。
 * @property stopWait 停止時等背景工作結束、等取得寫出的鎖各自的上限。
 * @property publisherDispatcher 背景寫出工作執行的 dispatcher。背景工作不屬於任何呼叫者的工作。測試可換成虛擬時間的排程。
 * @property write 以整個取代的方式寫出一份紀錄的文字；失敗時拋出例外。沒有紀錄檔時為 null。
 */
internal class AutotestPendingWaits(
    private val runId: String,
    private val target: String,
    private val phase: String,
    private val clock: Clock,
    private val stopWait: Duration = STOP_WAIT,
    private val publisherDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val write: ((String) -> Unit)?,
) {
    /** 等待紀錄寫入失敗的專用 logger。 */
    private val logger = mahjongCraftLogger(AutotestPendingWaits::class)

    /** 保護 [waits]、[nextId]、[revision] 與 [failedWrites] 的鎖。 */
    private val lock = Any()

    /** 還在進行的等待，以編號為鍵，依開始順序。 */
    private val waits = LinkedHashMap<Long, AutotestPendingWait>()

    /** 上一項等待的編號。 */
    private var nextId = 0L

    /** 內容的版本，每次改變加一。 */
    private var revision = 0L

    /** 寫出失敗的次數。 */
    private var failedWrites = 0L

    /** 最後成功寫出的版本。只在寫出時讀寫，寫出由 [publishLock] 依序進行。 */
    private var publishedRevision = -1L

    /** 讓寫出依序進行的鎖。持有它時只在取得內容的片刻持有 [lock]，寫檔時不持有 [lock]。 */
    private val publishLock = ReentrantLock()

    /** 寫出紀錄的背景工作。還沒開始或已停止時為 null。 */
    private var publisher: Job? = null

    /** 背景寫出工作。只供測試確認停止後它已結束。 */
    internal val publisherJob: Job?
        @Synchronized get() = publisher ?: stoppedPublisher

    /** 停止時取下的背景工作。只供測試確認它已結束。 */
    private var stoppedPublisher: Job? = null

    /** 是否已停止，停止後不再開始。 */
    private var stopped = false

    /** 停止時的最後一次寫出已完成或已放棄，之後不再寫出。 */
    @Volatile
    private var closed = false

    /** 停止時的最後一次寫出完成或放棄時完成，讓每個呼叫 [stop] 的一方都等到這時才返回。 */
    private val finalPublication = CompletableFuture<Unit>()

    /** 第一個停止的一方是否正在等背景工作結束。只供測試確認停止先等背景工作、再寫出最後一次。 */
    @Volatile
    internal var awaitingPublisherEnd: Boolean = false
        private set

    /** 是否已有一方開始停止。只供測試確認停止的先後。 */
    internal val stopClaimed: Boolean
        @Synchronized get() = stopped

    /** 正在等最後一次寫出完成或放棄的停止呼叫數。只供測試確認後到的停止已在等。 */
    internal val finalPublicationWaiters: Int
        get() = finalPublication.numberOfDependents

    /**
     * 登記一項開始的等待。
     *
     * @param owner 哪一邊在等，`client` 或 `server`。
     * @param step 所屬步驟的識別碼。
     * @param operation 在等什麼。
     * @param gameTime 目前的世界遊戲時間。不在世界中時為 null。
     * @return 等待結束時關閉的登記。
     */
    fun register(owner: String, step: String, operation: String, gameTime: Long?): Registration = synchronized(lock) {
        val id = ++nextId
        waits[id] = AutotestPendingWait(
            id = id,
            owner = owner,
            step = step,
            operation = operation,
            startedGameTime = gameTime,
            startedAt = clock.instant().toString(),
            observation = null,
            observedGameTime = null,
        )
        revision++
        Registration(id)
    }

    /**
     * 目前的紀錄內容，與它的版本一致。
     *
     * @return 依開始順序排列的紀錄。
     */
    fun snapshot(): AutotestPendingWaitRecord = synchronized(lock) {
        AutotestPendingWaitRecord(
            runId = runId,
            target = target,
            phase = phase,
            revision = revision,
            updatedAt = clock.instant().toString(),
            failedWrites = failedWrites,
            waits = waits.values.toList(),
        )
    }

    /** 開始在背景定期寫出紀錄。沒有紀錄檔、已經開始或已停止時不做任何事。 */
    @Synchronized
    fun start() {
        if (write == null || publisher != null || stopped) return
        publisher = CoroutineScope(publisherDispatcher + CoroutineName("MahjongCraft autotest pending waits")).launch {
            while (true) {
                publishLock.withLock {
                    // 排在其他寫出之後才取得鎖時，停止可能已經放棄最後一次寫出；已被停止就不再寫出。
                    if (!closed && isActive) publishLocked()
                }
                publicationPause()
            }
        }
    }

    /**
     * 停止背景寫出並寫出最後一次，之後不再寫出。每個呼叫的一方都等最後一次寫出完成或放棄後才返回。
     *
     * - 第一個呼叫的一方停止背景工作並等它結束，再取得寫出的鎖寫出當下的內容；兩次等待各最多 [stopWait]。等背景工作逾時時仍嘗試取得
     *   鎖，鎖可能已在這期間釋放。上限為零時不等背景工作，只嘗試取得一次鎖。
     * - 背景的寫出一直沒有結束而取不到鎖，或第一個呼叫的一方在等待中被中斷時，放棄最後一次寫出並記錄；被中斷時保留中斷狀態。
     *   卡住的那次寫出之後若繼續，仍會寫出它自己較舊的內容，除此之外不再寫出。
     * - 寫檔本身卡住時沒有上限，與寫出報告相同。
     */
    fun stop() {
        val first: Boolean
        val job: Job?
        synchronized(this) {
            first = !stopped
            stopped = true
            job = publisher
            publisher = null
            stoppedPublisher = job
        }
        if (!first) {
            finalPublication.join()
            return
        }
        try {
            var abandoned = "an earlier write did not finish"
            val acquired = try {
                job?.let {
                    awaitingPublisherEnd = true
                    try {
                        awaitPublisherEnd(it, stopWait)
                    } finally {
                        awaitingPublisherEnd = false
                    }
                }
                publishLock.tryLock(stopWait.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                abandoned = "the stop was interrupted: $interrupted"
                false
            }
            if (acquired) {
                try {
                    publishLocked()
                } finally {
                    closed = true
                    publishLock.unlock()
                }
            } else {
                closed = true
                logger.warn("Gave up the last write of the autotest pending waits of {} {}: {}", target, phase, abandoned)
            }
        } finally {
            closed = true
            finalPublication.complete(Unit)
        }
    }

    /** 內容的版本比最後成功寫出的新時寫出一次。依序進行；停止後不再寫出。 */
    internal fun publishIfChanged() {
        publishLock.withLock {
            if (!closed) publishLocked()
        }
    }

    /** 在持有 [publishLock] 時寫出一次，見 [publishIfChanged]。 */
    private fun publishLocked() {
        val writer = write ?: return
        val record = snapshot()
        if (record.revision == publishedRevision) return
        try {
            writer(JSON.encodeToString(AutotestPendingWaitRecord.serializer(), record))
            publishedRevision = record.revision
        } catch (error: Exception) {
            synchronized(lock) { failedWrites++ }
            logger.warn("Could not write the autotest pending waits of {} {}", target, phase, error)
        }
    }

    /**
     * 一項等待的登記。
     *
     * @property id 等待的編號。
     */
    inner class Registration internal constructor(private val id: Long) : AutoCloseable {
        /**
         * 記下最後一次檢查看到的情況。與上次相同時不算改變；等待已結束時沒有作用。
         *
         * @param observation 看到的情況。
         * @param gameTime 目前的世界遊戲時間。不在世界中時為 null。
         */
        fun observe(observation: String, gameTime: Long?) = synchronized(lock) {
            val wait = waits[id] ?: return@synchronized
            if (wait.observation == observation && wait.observedGameTime == gameTime) return@synchronized
            waits[id] = wait.copy(observation = observation, observedGameTime = gameTime)
            revision++
        }

        /** 等待結束，從紀錄移除。重複呼叫沒有作用。 */
        override fun close() = synchronized(lock) {
            if (waits.remove(id) != null) revision++
        }
    }

    companion object {
        /** 背景寫出紀錄的間隔。只決定紀錄多新，不決定任何檢查。 */
        val PUBLISH_INTERVAL: Duration = 1.seconds

        /** 停止時等背景工作結束、等取得寫出的鎖各自的預設上限。 */
        val STOP_WAIT: Duration = 5.seconds

        /** 紀錄檔名稱的結尾，接在 `<模組>-<段>` 之後。 */
        const val FILE_SUFFIX: String = "-pending-waits.json"

        /** 寫出紀錄用的 JSON 設定。 */
        private val JSON = Json { prettyPrint = true }

        /** 背景寫出兩輪之間的暫停，見 [PUBLISH_INTERVAL]。以實際時間計，只決定紀錄多新，不決定任何檢查的結果。 */
        @Suppress("AutotestTimedWait")
        private suspend fun publicationPause() = delay(PUBLISH_INTERVAL)

        /**
         * 取消背景寫出工作並等它結束，最多 [budget]。取消不會中斷正在寫檔的那一輪，所以這裡會等那一輪寫完或逾時。
         *
         * - 以實際時間計，只限制停止最多等多久，不決定任何檢查的結果。
         * - 上限為零時不等；無限時一直等。
         * - 呼叫的執行緒被中斷時丟出 [InterruptedException]。
         *
         * @param job 背景寫出工作。
         * @param budget 最多等多久。
         */
        @Suppress("AutotestTimedWait")
        private fun awaitPublisherEnd(job: Job, budget: Duration) {
            job.cancel()
            when {
                budget == Duration.ZERO -> Unit
                budget.isInfinite() -> runBlocking { job.join() }
                else -> runBlocking { withTimeoutOrNull(budget.inWholeMilliseconds) { job.join() } }
            }
        }

        /**
         * 寫到 [file] 的等待紀錄，以同一資料夾中的暫存檔整個取代。
         *
         * @param file 紀錄檔。
         * @param runId 所屬的那一輪的識別碼。
         * @param target 測試的模組名稱。
         * @param phase 哪一段。
         * @param clock 紀錄時間的時鐘。
         * @return 等待紀錄，還沒開始寫出。
         */
        fun toFile(file: Path, runId: String, target: String, phase: String, clock: Clock): AutotestPendingWaits = AutotestPendingWaits(
            runId = runId,
            target = target,
            phase = phase,
            clock = clock,
            write = { text -> AutotestRunEvidence.writeAtomically(file, text) },
        )

        /**
         * 只保存在記憶體的等待紀錄，例如不經過 Gradle 執行時。
         *
         * @param phase 哪一段。
         * @param clock 紀錄時間的時鐘。
         * @return 等待紀錄。
         */
        fun inMemory(phase: String, clock: Clock): AutotestPendingWaits = AutotestPendingWaits(runId = "", target = "", phase = phase, clock = clock, write = null)
    }
}
