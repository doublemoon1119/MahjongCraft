package com.doublemoon1119.mahjongcraft.consumer

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryLog
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryLogLevel
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryConnections
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryStore
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 以發布的函式庫建立並重新開啟一個歷史資料庫檔案。 */
class PublishedHistoryStorageTest {
    /** 重新開啟後讀到與建立時相同的統計。 */
    @Test
    fun aDatabaseFileIsCreatedAndReopened() = runTest {
        val path = Path(SystemTemporaryDirectory, "mahjongcraft-consumer-${Uuid.random()}", "history.db").toString()

        val created = SqliteHistoryStore.open(fileConnections(path), NoLog)
        val statistics = created.readStatistics()
        created.close()
        val reopened = SqliteHistoryStore.open(fileConnections(path), NoLog)

        assertEquals(statistics, reopened.readStatistics())
        reopened.close()
    }

    /** 不留下任何記錄。 */
    private object NoLog : HistoryLog {
        override fun isEnabled(source: String, level: HistoryLogLevel): Boolean = false

        override fun log(source: String, level: HistoryLogLevel, message: String, cause: Throwable?) = Unit
    }
}

/**
 * 這個平台連線到檔案的方式。
 *
 * @param path 資料庫檔案位置。
 * @return 連線來源。
 */
internal expect fun fileConnections(path: String): SqliteHistoryConnections
