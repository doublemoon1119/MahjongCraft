package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ExposedTransactionDriverTest {
    @Test
    fun `a failed transaction rolls back writes made through both Exposed and SQLDelight`() {
        val store = SqliteHistoryStore.open(createTempDirectory("mahjongcraft-history-bridge-").resolve("history.sqlite"))
        try {
            val failure = RollbackSentinel()
            val thrown = assertFailsWith<RollbackSentinel> {
                store.leasedTransaction {
                    HistoryRecordingStopTable.insert {
                        it[matchId] = MATCH_ID
                        it[reason] = "test"
                    }
                    store.historyDatabase.historyTombstoneQueries.insert(match_id = MATCH_ID, pruned_at_epoch_millis = 1L, reason = "test")
                    assertEquals(1L, HistoryRecordingStopTable.selectAll().count())
                    assertTrue(store.isTombstoned(MATCH_ID))
                    throw failure
                }
            }
            assertSame(failure, thrown)
            store.leasedTransaction {
                assertEquals(0L, HistoryRecordingStopTable.selectAll().count())
                assertFalse(store.isTombstoned(MATCH_ID))
            }
            store.leasedTransaction {
                store.historyDatabase.historyTombstoneQueries.insert(match_id = MATCH_ID, pruned_at_epoch_millis = 1L, reason = "test")
            }
            store.leasedTransaction { assertTrue(store.isTombstoned(MATCH_ID)) }
        } finally {
            store.close()
        }
    }

    @Test
    fun `queries refuse to run outside the store's own transaction`() {
        val directory = createTempDirectory("mahjongcraft-history-bridge-owner-")
        val first = SqliteHistoryStore.open(directory.resolve("first.sqlite"))
        val second = SqliteHistoryStore.open(directory.resolve("second.sqlite"))
        try {
            assertFailsWith<IllegalStateException> { first.historyDatabase }
            second.leasedTransaction { assertFailsWith<IllegalStateException> { first.historyDatabase } }
        } finally {
            first.close()
            second.close()
        }
    }

    @Test
    fun `the bridge does not open a transaction of its own`() {
        val store = SqliteHistoryStore.open(createTempDirectory("mahjongcraft-history-bridge-transaction-").resolve("history.sqlite"))
        try {
            store.leasedTransaction {
                assertFailsWith<UnsupportedOperationException> { store.historyDatabase.transaction { } }
            }
            transaction(store.database) { assertFalse(store.isTombstoned(MATCH_ID)) }
        } finally {
            store.close()
        }
    }

    /** 兩邊都寫入之後才丟出的失敗，用來確認交易是因為它而回滾。 */
    private class RollbackSentinel : RuntimeException("fail after both writes")

    private companion object {
        /** 測試用的對局識別字串。 */
        const val MATCH_ID = "00000000-0000-4000-8000-000000000001"
    }
}
