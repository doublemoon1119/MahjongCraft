package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskUsage
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 一個歷史資料庫的連線來源。資料庫的位置、連線方式與檔案大小由平台提供，其餘邏輯都在共用程式中。
 *
 * JVM 與 Node 有現成的實作。其他環境（例如瀏覽器）由使用這個模組的一方實作。
 *
 * 實作以 [SqliteFailureException] 回報 SQLite 的失敗，連線的 [SqlDriver] 在執行語句時也一樣。
 */
interface SqliteHistoryConnections {
    /** 資料庫的位置，寫進錯誤訊息與記錄。 */
    val location: String

    /**
     * 執行資料庫操作的 dispatcher。歷史資料庫自己切換到這裡，再呼叫這個來源、執行語句、壓縮與解壓，所以呼叫端不必先切換。
     *
     * 連線會占用執行緒等待磁碟時，要提供適合阻塞的 dispatcher。
     */
    val dispatcher: CoroutineDispatcher

    /**
     * 開始寫入交易的語句。語句完成時必須已經取得寫入鎖。
     *
     * 覆寫時回傳固定的語句，不能包含任何來自外部的內容。
     */
    val beginWrite: String
        get() = "BEGIN IMMEDIATE"

    /**
     * 確認資料庫是否已經存在。不存在時先準備好位置，例如建立資料夾，讓接下來的 [connect] 可以建立資料庫。
     *
     * @return 資料庫已經存在時為 true。
     * @throws kotlinx.io.IOException 無法準備位置時。
     */
    suspend fun prepareLocation(): Boolean

    /**
     * 開啟一條新的連線。連線由歷史資料庫使用，用完以 [SqlDriver.close] 關閉。
     *
     * - 一個 [SqlDriver] 是固定的一條連線，直到關閉為止；沒有進行中的交易，由歷史資料庫自己執行 `BEGIN`、`COMMIT` 與 `ROLLBACK`。
     * - 資料庫被其他連線鎖住時最多等待 [BUSY_TIMEOUT]，外鍵檢查關閉。
     * - [SqlDriver.execute] 必須把語句執行到結束，包括會逐列推進的 PRAGMA，例如 `incremental_vacuum`。
     * - 開啟途中失敗或被取消時，由實作關閉已經開啟的連線。
     *
     * @param createIfMissing 資料庫不存在時是否建立。
     * @return 新的連線。
     * @throws SqliteFailureException 無法開啟時，包括資料庫不存在而 [createIfMissing] 為 false。
     */
    suspend fun connect(createIfMissing: Boolean): SqlDriver

    /**
     * 讀取資料庫目前使用的空間：主檔、WAL 與共享記憶體檔。呼叫期間有一條讀過資料庫的連線保持開啟。
     *
     * @return 各檔案的大小。不存在的 WAL 與共享記憶體檔為 0。
     * @throws IllegalStateException 讀不到大小時。大小未知時不得回報 0。
     */
    suspend fun diskUsage(): HistoryDiskUsage

    /** 各平台共同的連線設定。 */
    companion object {
        /** 資料庫被其他連線鎖住時最多等待的時間。 */
        val BUSY_TIMEOUT: Duration = 3.seconds
    }
}
