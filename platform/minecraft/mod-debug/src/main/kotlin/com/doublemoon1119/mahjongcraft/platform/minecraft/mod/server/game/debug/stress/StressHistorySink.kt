package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryOutboxWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** 處理壓力測試待寫佇列的背景工作。 */
sealed interface StressHistorySink {
    /** 是否發生錯誤或暫停。 */
    suspend fun failed(): Boolean

    /**
     * 停止背景工作；有資料庫時，最後寫入與關閉都及時回報成功才嘗試刪除產生的檔案，否則保留。
     *
     * @return 沒有留下檔案時為 `true`；有檔案保留（見伺服器日誌）時為 `false`。
     */
    suspend fun close(): Boolean

    /** 不等待地取消背景工作並釋放外部資源，不刪除檔案。可從任何執行緒呼叫，可重複呼叫。 */
    fun abandon()

    /**
     * 以正式寫入流程寫進獨立資料庫。
     *
     * @property writer 背景寫入元件。
     * @property databasePath 壓力測試資料庫檔案。
     * @property closeTimeout 等停止與資料庫關閉完成的上限。
     * @property detachAndAwaitClosed 停止寫入並等資料庫關閉，傳入等待上限；最後寫入正常結束而且資料庫關閉完成時回傳 `true`。
     * @param closeDispatcher 執行關閉與刪除的 dispatcher。
     */
    class Database internal constructor(
        val writer: HistoryOutboxWriter,
        val databasePath: Path,
        private val closeTimeout: Duration,
        private val detachAndAwaitClosed: suspend (Duration) -> Boolean,
        closeDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : StressHistorySink {
        /** 執行關閉與刪除的背景工作。不隨任何呼叫端取消。 */
        private val closeScope = CoroutineScope(SupervisorJob() + closeDispatcher)

        /** 測試用的停點：關閉決定開始時、停止寫入之前執行。必須在第一次 [close] 之前設定。 */
        internal var beforeClose: suspend () -> Unit = {}

        /**
         * 關閉與刪除的決定，在 [closeScope] 執行。
         *
         * - null：還沒有呼叫過 [close]。
         * - 非 null：已經開始；可能還在等最後寫入、關閉或刪除，完成後是最終結果。
         */
        private val closeDecision = AtomicReference<Deferred<Boolean>?>(null)

        override suspend fun failed(): Boolean = writer.status().let { !it.databaseConnected || it.storagePaused || it.lastError != null }

        /**
         * 停止寫入；最後寫入與關閉都及時回報成功才嘗試刪除主檔與 SQLite 附屬檔，其他情況保留檔案並記錄路徑，由使用者手動刪除。
         * 底層等待拋出的取消會傳遞給呼叫端。
         *
         * - 同一個資料庫只做一次關閉與刪除的決定，由第一次呼叫在自己的背景工作（預設在 [Dispatchers.IO]）開始，從停止、等待到刪除都在那裡完成，
         *   不需要呼叫端的執行緒。之後或同時的呼叫等同一個結果，不再停止或刪除一次。
         * - 停止（等鎖、最後寫入、等關閉訊號）最多等 [closeTimeout]；逾時後停止照常在背景收尾，但不論結果都不刪檔。
         * - 只有最後寫入與關閉都在期限內回報成功時才嘗試刪除；回報失敗、逾時，或等待拋出取消以外的 [Exception] 時保留並記錄。
         * - 刪除失敗時記錄還留著的檔案；其他檔案照常刪除。
         * - 呼叫端被取消只是不再等待：決定照常完成，結果與磁碟上的檔案一致；保留時寫進伺服器日誌。
         *
         * @return 全部刪除時為 `true`；有檔案保留時為 `false`。
         */
        override suspend fun close(): Boolean {
            val decision = closeDecision.get() ?: closeScope.async(start = CoroutineStart.LAZY) { closeOnce() }.let { created ->
                val decided = closeDecision.compareAndExchange(null, created)
                if (decided == null) created.also { it.start() } else decided.also { created.cancel() }
            }
            return decision.await()
        }

        /**
         * 實際的停止、等待與刪除，只由第一次 [close] 執行。
         *
         * @return 全部刪除時為 `true`；有檔案保留時為 `false`。
         */
        private suspend fun closeOnce(): Boolean {
            beforeClose()
            val closing = closeScope.async { detachAndAwaitClosed(closeTimeout) }
            val closed = try {
                withTimeoutOrNull(closeTimeout) { closing.await() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                logger.warn("Kept the stress test history database {} because closing it failed; delete it manually when no longer needed", databasePath, error)
                return false
            }
            return when (closed) {
                null -> false.also { logger.warn("Kept the stress test history database {} because it did not close within {}; delete it manually when no longer needed", databasePath, closeTimeout) }
                false -> false.also { logger.warn("Kept the stress test history database {} because its last write or close did not finish normally; delete it manually when no longer needed", databasePath) }
                true -> deleteFiles()
            }
        }

        /**
         * 刪除主檔與 SQLite 附屬檔；刪除失敗時記錄還留著的檔案，其他檔案照常刪除。
         *
         * @return 全部刪除時為 `true`。
         */
        private fun deleteFiles(): Boolean {
            val files = DATABASE_FILE_SUFFIXES.map { suffix -> databasePath.resolveSibling(databasePath.fileName.toString() + suffix) }
            return files.map { file ->
                try {
                    Files.deleteIfExists(file)
                    true
                } catch (error: IOException) {
                    logger.warn("Unable to delete the stress test history file {}; delete it manually", file, error)
                    false
                }
            }.all { it }
        }

        /** 只釋放、不刪檔（無法確認仍在背景收尾的工作已放手），記錄保留的檔案路徑。 */
        override fun abandon() {
            writer.releaseSession()
            logger.info("Kept the abandoned stress test history database {}; delete it manually when no longer needed", databasePath)
        }

        internal companion object {
            /** 資料庫主檔與 SQLite WAL／SHM 附屬檔的檔名後綴。 */
            private val DATABASE_FILE_SUFFIXES: List<String> = listOf("", "-wal", "-shm")

            /** 等資料庫關閉完成的上限。 */
            val CLOSE_TIMEOUT: Duration = 10.seconds

            /** 記錄保留的檔案。 */
            private val logger = mahjongCraftLogger(Database::class)
        }
    }

    /**
     * 以與寫入元件相同的批次大小與輪詢間隔，把待寫事件編碼成持久化格式後直接確認移除。場次結束後的記錄狀態也一併確認，
     * 如同已封存。
     *
     * @property job 背景工作。
     * @property failure 背景工作是否已因錯誤停止。
     */
    class EncodeOnly internal constructor(
        private val job: Job,
        private val failure: () -> Boolean,
    ) : StressHistorySink {
        override suspend fun failed(): Boolean = failure()
        override suspend fun close(): Boolean = true.also { job.cancelAndJoin() }

        override fun abandon() = job.cancel()

        /** 等背景工作結束，不取消它。 */
        internal suspend fun awaitStopped() = job.join()
    }

    /** 不記錄歷史，沒有背景工作。 */
    data object Disabled : StressHistorySink {
        override suspend fun failed(): Boolean = false
        override suspend fun close(): Boolean = true

        override fun abandon() = Unit
    }
}
