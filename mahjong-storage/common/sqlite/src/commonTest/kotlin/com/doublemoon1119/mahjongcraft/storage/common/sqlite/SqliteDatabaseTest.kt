package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.executeSql
import com.doublemoon1119.mahjongcraft.storage.common.testing.readFile
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import com.doublemoon1119.mahjongcraft.storage.common.testing.writeFile
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** 以不屬於任何資料的結構驗證 [SqliteDatabase]：行為與錯誤訊息都只取自傳入的 [SqliteSchema]。 */
class SqliteDatabaseTest {
    /** 寫入的內容在關閉後重新開啟仍在；失敗的交易不留下內容。 */
    @Test
    fun `committed values survive reopening and failed transactions leave nothing`() = runTest {
        val path = newPath()
        val created = openSample(path)
        created.writeTransaction { database.executeSql("INSERT INTO sample (value) VALUES (1)") }
        assertFailsWith<IllegalArgumentException> {
            created.writeTransaction {
                database.executeSql("INSERT INTO sample (value) VALUES (2)")
                throw IllegalArgumentException("The operation failed")
            }
        }
        created.close()
        assertTrue(created.awaitClosed(5.seconds))
        assertFailsWith<IllegalStateException> { created.transaction { values() } }

        val reopened = openSample(path)
        assertEquals(listOf<Long?>(1L), reopened.transaction { values() })
        reopened.close()
    }

    /** 舊版資料庫升級到目前版本，既有內容保留。 */
    @Test
    fun `an older database is upgraded and keeps its values`() = runTest {
        val path = newPath()
        openSample(path).apply { writeTransaction { database.executeSql("INSERT INTO sample (value) VALUES (3)") } }.close()

        val upgraded = openSample(path, sampleSchema(currentVersion = 2, 1 to { connection -> connection.run("UPDATE sample SET value = value + 1") }))

        assertEquals(listOf<Long?>(4L), upgraded.transaction { values() })
        upgraded.close()
    }

    /** 較新的版本與損壞的檔案都不能開啟，訊息使用這種資料庫的名稱，檔案維持原樣。 */
    @Test
    fun `newer and damaged databases are refused under the name of the schema`() = runTest {
        val newer = newPath()
        openSample(newer, sampleSchema(currentVersion = 2)).close()
        val damaged = newPath()
        writeFile(damaged, ByteArray(4096) { 1 })

        mapOf(newer to "was written by a newer MahjongCraft", damaged to "is damaged or is not a sample database").forEach { (path, problem) ->
            val content = readFile(path)
            val message = assertFailsWith<IllegalStateException> { openSample(path) }.message.orEmpty()
            assertTrue(message.startsWith("Sample database $path $problem"), message)
            assertContentEquals(content, readFile(path))
        }
    }

    /**
     * 讀出測試表的所有值。
     *
     * @return 依寫入順序排列的值。
     */
    private suspend fun SqliteTransaction<SqlDriver>.values(): List<Long?> = database.readRows("SELECT value FROM sample ORDER BY rowid") { it.getLong(0) }

    /**
     * 新的暫存資料夾中的檔案位置。
     *
     * @return 尚不存在的檔案。
     */
    private fun newPath(): Path = createTestDirectory("mahjongcraft-sqlite-database-").resolve("sample.sqlite")
}
