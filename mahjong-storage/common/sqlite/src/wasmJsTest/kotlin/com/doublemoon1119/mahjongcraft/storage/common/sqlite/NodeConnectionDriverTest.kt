package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.executeSql
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證 `node:sqlite` 連線與 JDBC 不同、必須在這裡處理的行為。 */
class NodeConnectionDriverTest {
    /** `node:sqlite` 讀回文字時停在第一個 NUL，因此含 NUL 的文字直接拒絕，不寫入讀不回來的內容。 */
    @Test
    fun `text with a nul character is refused`() = runTest {
        val connection = fileConnections(createTestDirectory("mahjongcraft-sqlite-node-").resolve("node.sqlite").toString()).connect(createIfMissing = true)
        connection.closing {
            it.executeSql("CREATE TABLE sample (value TEXT)")

            assertFailsWith<IllegalArgumentException> { it.executeSql("INSERT INTO sample (value) VALUES (?)", "before \u0000 after") }

            assertEquals(listOf<Long?>(0L), it.readRows("SELECT count(*) FROM sample") { row -> row.getLong(0) })
        }
    }
}
