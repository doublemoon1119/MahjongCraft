package com.doublemoon1119.mahjongcraft.storage.statistics.sqlite

import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSnapshot
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import kotlinx.coroutines.runBlocking
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
import kotlin.test.Test

/** 比對對局數據資料庫的資料表結構與結構檔。 */
class FormatSnapshotTest {
    /** 新建的對局數據資料庫，其資料表、索引、檔案設定與版本，與已提交的結構檔一致。 */
    @Test
    fun `the statistics database matches the committed structure file`() = runBlocking<Unit> {
        val path = createTempDirectory("mahjongcraft-statistics-format-").resolve("statistics.sqlite")
        SqliteMatchStatisticsStore.open(fileConnections(path.toString()), emptyPersistenceRegistries().componentViews, SilentStorageLog).close()
        val snapshot = FormatSnapshot()
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { statement ->
                val schema = statement.executeQuery("SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL ORDER BY type, name").use { rows ->
                    buildList {
                        while (rows.next()) add("${rows.getString(1)} ${rows.getString(2)}: ${rows.getString(3)}")
                    }
                }
                snapshot.lines(section = "schema", lines = schema)
                val settings = FILE_SETTINGS.associateWith { pragma ->
                    statement.executeQuery("PRAGMA $pragma").use { rows -> if (rows.next()) rows.getString(1) else "" }
                }
                snapshot.table(section = "file settings", rows = settings + ("statistics_schema_version" to SqliteMatchStatisticsStore.SCHEMA_VERSION.toString()))
            }
        }

        FormatContractFiles.assertText(relativePath = "mahjong-storage-statistics-sqlite.format", actual = snapshot.render())
    }

    private companion object {
        /** 會留在檔案裡、影響之後開啟方式的設定。 */
        val FILE_SETTINGS: List<String> = listOf("auto_vacuum", "journal_mode", "user_version", "application_id", "encoding", "page_size")
    }
}
