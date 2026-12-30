package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.NodeSqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 以平台實際使用的設定驗證 Node 的連線。其他測試共用的連線改用不切換執行緒的 dispatcher。 */
class NodeHistoryConnectionsTest {
    /** 使用預設的 dispatcher 時，重新開啟檔案後，寫入的事件還在。 */
    @Test
    fun `an event written with the default dispatcher is kept in the file`() = runTest {
        val path = createTestDirectory("mahjongcraft-history-node-connections-").resolve("history.sqlite").toString()
        val matchId = Uuid.random().toString()

        val created = SqliteHistoryStore.open(NodeSqliteConnections(path), SilentStorageLog)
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
        val reopened = SqliteHistoryStore.open(NodeSqliteConnections(path), SilentStorageLog)
        val statistics = reopened.readStatistics()
        reopened.close()

        assertEquals(1L, statistics.pendingEventCount)
        assertEquals(setOf(matchId), statistics.matchStates.keys)
    }
}
