package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import java.sql.DriverManager
import java.sql.SQLException
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 資料庫邊界自己開始、提交與回滾交易，以及具名查詢只在交易中執行。 */
class StoreTransactionTest {
    /** 交易失敗時所有寫入一起回滾；之後同一個執行緒的新交易照常寫入。 */
    @Test
    fun `a failed transaction rolls back every write and the next one succeeds`() {
        withStore { store ->
            val failure = RollbackSentinel()
            val thrown = assertFailsWith<RollbackSentinel> {
                store.leasedTransaction {
                    store.historyDatabase.historyRecordingStopQueries.insertIgnoringDuplicate(match_id = MATCH_ID, reason = "test")
                    store.historyDatabase.historyTombstoneQueries.insert(match_id = MATCH_ID, pruned_at_epoch_millis = 1L, reason = "test")
                    assertTrue(store.historyDatabase.historyRecordingStopQueries.existsForMatch(MATCH_ID).executeAsOne())
                    assertTrue(store.isTombstoned(MATCH_ID))
                    throw failure
                }
            }
            assertSame(failure, thrown)
            store.leasedTransaction {
                assertFalse(store.historyDatabase.historyRecordingStopQueries.existsForMatch(MATCH_ID).executeAsOne())
                assertFalse(store.isTombstoned(MATCH_ID))
            }
            store.leasedTransaction {
                store.historyDatabase.historyTombstoneQueries.insert(match_id = MATCH_ID, pruned_at_epoch_millis = 1L, reason = "test")
            }
            assertTrue(store.leasedTransaction { store.isTombstoned(MATCH_ID) })
        }
    }

    /** 交易中再次呼叫同一個資料庫時加入原本的交易：外層失敗時內層的寫入一起回滾。 */
    @Test
    fun `a nested call joins the outer transaction and rolls back with it`() {
        withStore { store ->
            val failure = RollbackSentinel()
            assertSame(
                expected = failure,
                actual = assertFailsWith<RollbackSentinel> {
                    store.leasedTransaction {
                        store.leasedTransaction {
                            store.historyDatabase.historyTombstoneQueries.insert(match_id = MATCH_ID, pruned_at_epoch_millis = 1L, reason = "inner")
                        }
                        assertTrue(store.isTombstoned(MATCH_ID))
                        throw failure
                    }
                },
            )
            assertFalse(store.leasedTransaction { store.isTombstoned(MATCH_ID) })
        }
    }

    /** 內層失敗被外層接住時，外層照常提交，失敗之前與之後的寫入都保留。 */
    @Test
    fun `a caught inner failure keeps the outer transaction`() {
        withStore { store ->
            val failure = RollbackSentinel()
            store.leasedTransaction {
                store.historyDatabase.historyRecordingStopQueries.insertIgnoringDuplicate(match_id = MATCH_ID, reason = "before")
                val caught = runCatching {
                    store.leasedTransaction {
                        store.historyDatabase.historyTombstoneQueries.insert(match_id = MATCH_ID, pruned_at_epoch_millis = 1L, reason = "inner")
                        throw failure
                    }
                }.exceptionOrNull()
                assertSame(failure, caught)
                store.historyDatabase.historyGapQueries.insertIgnoringDuplicate(match_id = MATCH_ID, first_missing_sequence = 2L)
            }
            store.leasedTransaction {
                assertEquals("before", store.historyDatabase.historyRecordingStopQueries.reasonForMatch(MATCH_ID).executeAsOne())
                assertTrue(store.isTombstoned(MATCH_ID))
                assertEquals(2L, store.historyDatabase.historyGapQueries.firstMissingSequence(MATCH_ID).executeAsOne())
            }
        }
    }

    /**
     * 會寫入的交易一開始就取得寫入鎖：
     *
     * - 交易中只讀過資料時，另一條連線（例如外部的 SQLite 工具）不等待就寫入會失敗；
     * - 一般交易只讀過資料時，另一條連線照常寫入；
     * - 會寫入的交易之後照常寫入並提交。
     */
    @Test
    fun `a write transaction holds the write lock from its start`() {
        withStore { store ->
            store.leasedWriteTransaction {
                assertFalse(store.isTombstoned(MATCH_ID))
                assertFailsWith<SQLException> { writeFromOtherConnection(store, OTHER_MATCH_ID) }
                store.historyDatabase.historyTombstoneQueries.insert(match_id = MATCH_ID, pruned_at_epoch_millis = 1L, reason = "write")
            }
            store.leasedTransaction {
                assertFalse(store.isTombstoned(OTHER_MATCH_ID))
                writeFromOtherConnection(store, OTHER_MATCH_ID)
            }
            store.leasedTransaction {
                assertTrue(store.isTombstoned(MATCH_ID))
                assertTrue(store.isTombstoned(OTHER_MATCH_ID))
            }
        }
    }

    /** 具名查詢只能在自己資料庫的交易中執行：交易之外與另一個資料庫的交易之中都拒絕。 */
    @Test
    fun `queries refuse to run outside the store's own transaction`() {
        val directory = createTempDirectory("mahjongcraft-history-transaction-owner-")
        val first = SqliteHistoryStore.open(directory.resolve("first.sqlite"))
        val second = SqliteHistoryStore.open(directory.resolve("second.sqlite"))
        try {
            assertFailsWith<IllegalStateException> { first.historyDatabase.historyTombstoneQueries.countAll().executeAsOne() }
            second.leasedTransaction {
                assertFailsWith<IllegalStateException> { first.historyDatabase.historyTombstoneQueries.countAll().executeAsOne() }
            }
        } finally {
            first.close()
            second.close()
        }
    }

    /** 產生的 `transaction {}` 不會另外開交易。 */
    @Test
    fun `generated transactions are refused`() {
        withStore { store ->
            store.leasedTransaction {
                assertFailsWith<UnsupportedOperationException> { store.historyDatabase.transaction { } }
            }
            assertFalse(store.leasedTransaction { store.isTombstoned(MATCH_ID) })
        }
    }

    /**
     * 在新的暫存資料庫上執行 [action]，結束後關閉。
     *
     * @param action 使用資料庫的測試內容。
     */
    private fun withStore(action: (SqliteHistoryStore) -> Unit) {
        val store = SqliteHistoryStore.open(createTempDirectory("mahjongcraft-history-transaction-").resolve("history.sqlite"))
        try {
            action(store)
        } finally {
            store.close()
        }
    }

    /**
     * 以資料庫邊界之外、不等待忙碌的另一條連線寫入一筆清理紀錄。
     *
     * @param store 資料庫邊界。
     * @param matchId 清理紀錄的對局識別字串。
     * @throws SQLException 另一條連線持有寫入鎖時拋出。
     */
    private fun writeFromOtherConnection(store: SqliteHistoryStore, matchId: String) {
        DriverManager.getConnection("jdbc:sqlite:${store.path}").use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("PRAGMA busy_timeout = 0")
                statement.execute("INSERT INTO history_tombstone(match_id, pruned_at_epoch_millis, reason) VALUES ('$matchId', 1, 'other')")
            }
        }
    }

    /** 寫入之後才丟出的失敗，用來確認交易是因為它而回滾。 */
    private class RollbackSentinel : RuntimeException("fail after the writes")

    private companion object {
        /** 測試用的對局識別字串。 */
        const val MATCH_ID = "00000000-0000-4000-8000-000000000001"

        /** 另一條連線寫入的對局識別字串。 */
        const val OTHER_MATCH_ID = "00000000-0000-4000-8000-000000000002"
    }
}
