package com.doublemoon1119.mahjongcraft.consumer

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryLog
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryLogLevel
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.PendingHistoryRecord
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryConnections
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryStore
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.appendPending
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 以發布的函式庫把對局紀錄寫進資料庫檔案，並在重新開啟後讀回。 */
class PublishedHistoryStorageTest {
    /** 重新開啟檔案後，寫入的事件還在。 */
    @Test
    fun aWrittenEventIsKeptInTheFile() = runTest {
        val path = Path(SystemTemporaryDirectory, "mahjongcraft-consumer-${Uuid.random()}", "history.db").toString()

        val matchId = Uuid.random().toString()

        val created = SqliteHistoryStore.open(fileConnections(path), NoLog)
        created.appendPending(
            PendingHistoryRecord(
                matchId = matchId,
                sequence = 1L,
                roundNumber = 1,
                occurredAtEpochMillis = 1_000L,
                payloadVersion = 1,
                payload = "{}",
            ),
        )
        created.close()
        val reopened = SqliteHistoryStore.open(fileConnections(path), NoLog)
        val statistics = reopened.readStatistics()
        reopened.close()

        assertEquals(1L, statistics.pendingEventCount)
        assertEquals(setOf(matchId), statistics.matchStates.keys)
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
