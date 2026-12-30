package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.executeSql
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證各平台現成的連線符合 [SqliteConnections] 的約定，讓共用程式在每個平台得到相同結果。 */
class SqliteConnectionsTest {
    /** 每條連線的忙碌等待時間與外鍵設定都相同。 */
    @Test
    fun `connections use the shared settings`() = runTest {
        val path = createTestDirectory("mahjongcraft-sqlite-settings-").resolve("database.sqlite")
        openSample(path).close()

        listOf(true, false).forEach { createIfMissing ->
            fileConnections(path.toString()).connect(createIfMissing).closing { connection ->
                val timeout = connection.readRows("PRAGMA busy_timeout") { it.getLong(0) }.single()
                assertEquals(SqliteConnections.BUSY_TIMEOUT.inWholeMilliseconds, timeout)
                assertEquals(0L, connection.readRows("PRAGMA foreign_keys") { it.getLong(0) }.single())
            }
        }
    }

    /** 只開啟既有檔案時，檔案不存在會以 SQLite 的「無法開啟」失敗，而且不建立檔案。 */
    @Test
    fun `an existing-only connection does not create a file`() = runTest {
        val path = createTestDirectory("mahjongcraft-sqlite-absent-").resolve("database.sqlite")

        val failure = assertFailsWith<SqliteFailureException> {
            fileConnections(path.toString()).connect(createIfMissing = false).closing { it.readRows("PRAGMA schema_version") { } }
        }

        assertEquals(SQLITE_CANTOPEN, failure.primaryCode)
        assertFalse(SystemFileSystem.exists(path))
    }

    /** 路徑含有網址的特殊字元、空白與非英文字時，建立、重新開啟與量測都使用同一個檔案。 */
    @Test
    fun `special characters in the path are kept`() = runTest {
        val path = createTestDirectory("mahjongcraft sqlite #1 100%20 資料-").resolve("a&b=c;d%.sqlite")

        openSample(path).close()

        assertTrue(SystemFileSystem.exists(path))
        val reopened = openSample(path)
        assertTrue(reopened.connections.diskUsage().databaseBytes > 0L)
        reopened.close()
    }

    /** 各種值寫入後原樣讀回，包括超過 2 的 53 次方的整數、空的位元組與 NULL。 */
    @Test
    fun `values keep their exact content`() = runTest {
        withSampleTable { connection ->
            val bytes = ByteArray(256) { it.toByte() }
            connection.executeSql("INSERT INTO sample (a, b, c, d) VALUES (?, ?, ?, ?)", Long.MAX_VALUE, Long.MIN_VALUE, "龍 😀 end", bytes)
            connection.executeSql("INSERT INTO sample (a, b, c, d) VALUES (?, ?, ?, ?)", null, 9_007_199_254_740_993L, "", ByteArray(0))

            val (first, second) = connection.readRows("SELECT a, b, c, d FROM sample ORDER BY rowid") {
                Row(it.getLong(0), it.getLong(1), it.getString(2), it.getBytes(3))
            }

            assertEquals(listOf<Any?>(Long.MAX_VALUE, Long.MIN_VALUE, "龍 😀 end"), listOf(first.a, first.b, first.c))
            assertContentEquals(bytes, first.d)
            assertEquals(listOf<Any?>(null, 9_007_199_254_740_993L, ""), listOf(second.a, second.b, second.c))
            assertContentEquals(ByteArray(0), second.d)
        }
    }

    /** 以整數讀取其他型別的內容時，照 SQLite 的規則轉換；以位元組讀取文字時得到 UTF-8。 */
    @Test
    fun `values of another type are converted like sqlite does`() = runTest {
        withSampleTable { connection ->
            val integers = connection.readRows("SELECT 2.9, -2.9, 1e30, -1e30, '12abc', 'abc', '99999999999999999999'") { row -> List(7) { row.getLong(it) } }.single()
            assertEquals(listOf<Long?>(2L, -2L, Long.MAX_VALUE, Long.MIN_VALUE, 12L, 0L, Long.MAX_VALUE), integers)
            assertContentEquals("龍".encodeToByteArray(), connection.readRows("SELECT '龍'") { it.getBytes(0) }.single())
        }
    }

    /** 語句失敗時回報 SQLite 的主要結果碼；連線可以重複關閉。 */
    @Test
    fun `failures carry the primary result code`() = runTest {
        withSampleTable { connection ->
            connection.executeSql("CREATE UNIQUE INDEX sample_a ON sample (a)")
            connection.executeSql("INSERT INTO sample (a) VALUES (1)")
            val failure = assertFailsWith<SqliteFailureException> { connection.executeSql("INSERT INTO sample (a) VALUES (1)") }
            assertEquals(SQLITE_CONSTRAINT, failure.primaryCode)
            assertFalse(failure.isBusy || failure.isDamaged)
            connection.close()
        }
    }

    /**
     * 在新的資料庫檔案上建立一個測試表，用完關閉連線。
     *
     * @param action 使用連線的測試內容。
     */
    private suspend fun withSampleTable(action: suspend (SqlDriver) -> Unit) {
        val path = createTestDirectory("mahjongcraft-sqlite-values-").resolve("values.sqlite")
        fileConnections(path.toString()).connect(createIfMissing = true).closing { connection ->
            connection.executeSql("CREATE TABLE sample (a INTEGER, b INTEGER, c TEXT, d BLOB)")
            action(connection)
        }
    }

    /**
     * 測試表的一列。
     *
     * @property a 第一個整數。
     * @property b 第二個整數。
     * @property c 文字。
     * @property d 位元組。
     */
    private class Row(val a: Long?, val b: Long?, val c: String?, val d: ByteArray?)

    private companion object {
        /** 無法開啟資料庫檔案的結果碼。 */
        const val SQLITE_CANTOPEN = 14

        /** 違反限制的結果碼。 */
        const val SQLITE_CONSTRAINT = 19
    }
}
