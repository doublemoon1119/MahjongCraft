package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.version.InvalidPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.version.MissingPersistenceMigrationException
import com.doublemoon1119.mahjongcraft.format.persistence.version.UnsupportedPersistenceSchemaVersionException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.SQLException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * 歷史資料庫的版本檢查與升級。
 *
 * 升級鏈以測試用的步驟代替：每份資料庫都由目前的程式寫出，再改寫版本列、改動結構或以測試鏈開啟，模擬舊版與新版程式寫出的
 * 檔案。除了直接測試升級交易重新讀取版本的一例，所有開啟都經過正式的開啟流程。
 */
class HistorySchemaUpgradeTest {
    /** 已是目前版本的資料庫直接開啟，不執行任何一步。 */
    @Test
    fun `a current database opens without running a step`() {
        val path = newPath()
        SqliteHistoryStore.open(path, chain(currentVersion = 2, 1 to { _ -> throw AssertionError("No step may run") })).close()

        SqliteHistoryStore.open(path, chain(currentVersion = 2, 1 to { _ -> throw AssertionError("No step may run") })).close()

        assertEquals(2, storedVersion(path))
    }

    /** 舊版資料庫依序執行每一步、改成目前版本並保留既有資料；再次開啟不重做。 */
    @Test
    fun `an older database runs every step in order and keeps its data`() {
        val path = newPath()
        SqliteHistoryStore.open(path).apply { appendPending(PENDING) }.close()
        val runs = AtomicInteger()
        val migrations = chain(
            currentVersion = 3,
            1 to { driver ->
                runs.incrementAndGet()
                driver.run("CREATE TABLE upgrade_log (step INTEGER NOT NULL)")
                driver.run("INSERT INTO upgrade_log (step) VALUES (1)")
            },
            2 to { driver ->
                runs.incrementAndGet()
                driver.run("INSERT INTO upgrade_log (step) VALUES (2)")
            },
        )

        SqliteHistoryStore.open(path, migrations).use { upgraded -> assertEquals(listOf(PENDING), upgraded.readPending(PENDING.matchId)) }
        SqliteHistoryStore.open(path, migrations).close()

        assertEquals(3, storedVersion(path))
        assertEquals(listOf(1L, 2L), query(path, "SELECT step FROM upgrade_log ORDER BY rowid"))
        assertEquals(2, runs.get())
    }

    /** 每一步在升級的連線與交易中執行：綁定參數的寫入讀得回來，另開交易被拒絕。 */
    @Test
    fun `steps run on the upgrade connection inside its transaction`() {
        val path = newPath()
        SqliteHistoryStore.open(path).close()
        val readBack = AtomicReference<Long?>()
        val migrations = chain(
            currentVersion = 2,
            1 to { driver ->
                driver.run("CREATE TABLE upgrade_log (step INTEGER NOT NULL)")
                driver.execute(identifier = null, sql = "INSERT INTO upgrade_log (step) VALUES (?)", parameters = 1) { bindLong(0, 7L) }
                readBack.set(
                    driver.executeQuery(
                        identifier = null,
                        sql = "SELECT step FROM upgrade_log",
                        mapper = { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null) },
                        parameters = 0,
                    ).value,
                )
                assertFailsWith<UnsupportedOperationException> { driver.newTransaction() }
            },
        )

        SqliteHistoryStore.open(path, migrations).close()

        assertEquals(7L, readBack.get())
        assertEquals(listOf(7L), query(path, "SELECT step FROM upgrade_log"))
    }

    /**
     * 後面的步驟失敗時，交易中的每項改動一起回滾：新表、寫入新表與既有表的資料、版本列都維持原狀，之後仍能以原本的
     * 程式開啟。
     */
    @Test
    fun `a failing step rolls back every earlier change`() {
        val path = newPath()
        SqliteHistoryStore.open(path).apply { appendPending(PENDING) }.close()
        val stepFailure = StepFailure()
        val migrations = chain(
            currentVersion = 3,
            1 to { driver ->
                driver.run("CREATE TABLE upgrade_log (step INTEGER NOT NULL)")
                driver.run("UPDATE history_pending_event SET payload = 'changed'")
            },
            2 to { driver ->
                driver.run("INSERT INTO upgrade_log (step) VALUES (2)")
                driver.run("UPDATE history_pending_event SET occurred_at_epoch_millis = 999")
                throw stepFailure
            },
        )

        assertSame(stepFailure, assertFailsWith<StepFailure> { SqliteHistoryStore.open(path, migrations) })

        assertEquals(1, storedVersion(path))
        assertFalse("upgrade_log" in tableNames(path))
        SqliteHistoryStore.open(path).use { reopened -> assertEquals(listOf(PENDING), reopened.readPending(PENDING.matchId)) }
    }

    /** 升級後缺少必要的表、欄位，或維度欄位不能是 null 時不提交，交易中的改動全部回滾。 */
    @Test
    fun `a step that leaves the wrong structure is rolled back`() {
        val cases = listOf(
            "DROP TABLE history_gap" to "is missing required tables: history_gap",
            "ALTER TABLE history_gap DROP COLUMN first_missing_sequence" to "is missing required columns of history_gap: first_missing_sequence",
            "ALTER TABLE history_match DROP COLUMN dimension_id; " +
                "ALTER TABLE history_match ADD COLUMN dimension_id TEXT NOT NULL DEFAULT 'overworld'"
                to "requires a dimension for every match",
        )
        cases.forEach { (statements, reason) ->
            val path = newPath()
            SqliteHistoryStore.open(path).close()
            val before = structure(path)
            val migrations = chain(
                currentVersion = 2,
                1 to { driver ->
                    driver.run("CREATE TABLE upgrade_log (step INTEGER NOT NULL)")
                    statements.split("; ").forEach { driver.run(it) }
                },
            )

            val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path, migrations) }

            assertMessageNamesFileAndRecovery(path, failure, reason)
            assertEquals(before, structure(path), statements)
        }
    }

    /** 一步把版本表改成不只一列時，重新讀取版本會發現並回滾。 */
    @Test
    fun `a step that breaks the version row is rolled back`() {
        val path = newPath()
        SqliteHistoryStore.open(path).close()
        val before = structure(path)
        val migrations = chain(
            currentVersion = 2,
            1 to { driver ->
                driver.run("CREATE TABLE upgrade_log (step INTEGER NOT NULL)")
                driver.run("ALTER TABLE history_schema_version RENAME TO old_version")
                driver.run("CREATE TABLE history_schema_version (id INTEGER, version INTEGER)")
                driver.run("INSERT INTO history_schema_version (id, version) SELECT id, version FROM old_version")
                driver.run("INSERT INTO history_schema_version (id, version) VALUES (2, 1)")
                driver.run("DROP TABLE old_version")
            },
        )

        val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path, migrations) }

        assertTrue(failure.message.orEmpty().contains("expected one version row, found 2"), failure.message)
        assertEquals(before, structure(path))
    }

    /** 結構檢查在升級之後：舊版缺少的表由升級補回時可以開啟，升級後的資料庫與新建的相同，舊資料保留，並改用 WAL。 */
    @Test
    fun `an upgraded database matches a newly created one`() {
        val created = newPath()
        val upgraded = newPath()
        SqliteHistoryStore.open(upgraded).apply { appendPending(PENDING) }.close()
        val gapDefinitions = query(upgraded, "SELECT sql FROM sqlite_master WHERE tbl_name = 'history_gap' AND sql IS NOT NULL ORDER BY type DESC") {
            it.getString(1)
        }
        execute(upgraded, "DROP TABLE history_gap")
        useRollbackJournal(upgraded)
        val migrations = chain(currentVersion = 2, 1 to { driver -> gapDefinitions.forEach { driver.run(it) } })
        SqliteHistoryStore.open(created, migrations).close()

        SqliteHistoryStore.open(upgraded, migrations).use { reopened -> assertEquals(listOf(PENDING), reopened.readPending(PENDING.matchId)) }

        assertEquals(structure(created), structure(upgraded))
        assertEquals("wal", journalMode(upgraded))
    }

    /** 較新程式寫出的資料庫被拒絕：先於結構檢查與 WAL，檔案內容與日誌模式都不變，訊息說明檔案位置、原因與處理方式。 */
    @Test
    fun `a newer database is refused before its structure is checked`() {
        val path = newPath()
        SqliteHistoryStore.open(path).close()
        execute(path, "UPDATE history_schema_version SET version = 2")
        execute(path, "DROP TABLE history_gap")
        useRollbackJournal(path)
        val before = Files.readAllBytes(path)

        val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }

        val cause = assertIs<UnsupportedPersistenceSchemaVersionException>(failure.cause)
        assertEquals(listOf(2, 1), listOf(cause.version, cause.currentVersion))
        assertMessageNamesFileAndRecovery(path, failure, "written by a newer MahjongCraft")
        assertUnchanged(path, before)
    }

    /** 升級鏈中間缺一步時，在執行任何一步、開始升級交易之前拒絕，檔案內容與日誌模式都不變。 */
    @Test
    fun `a gap in the chain is refused before any step runs`() {
        val path = newPath()
        SqliteHistoryStore.open(path).close()
        useRollbackJournal(path)
        val before = Files.readAllBytes(path)
        val runs = AtomicInteger()
        val migrations = chain(currentVersion = 3, 1 to { _ -> runs.incrementAndGet() })

        val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path, migrations) }

        val cause = assertIs<MissingPersistenceMigrationException>(failure.cause)
        assertEquals(listOf(2, 3), listOf(cause.sourceVersion, cause.targetVersion))
        assertMessageNamesFileAndRecovery(path, failure, "cannot be upgraded")
        assertEquals(0, runs.get())
        assertUnchanged(path, before)
    }

    /** 版本小於第一版時拒絕，檔案內容與日誌模式都不變。 */
    @Test
    fun `a version below the first one is refused`() {
        val path = newPath()
        SqliteHistoryStore.open(path).close()
        execute(path, "UPDATE history_schema_version SET version = 0")
        useRollbackJournal(path)
        val before = Files.readAllBytes(path)

        val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }

        assertEquals(0, assertIs<InvalidPersistenceSchemaVersionException>(failure.cause).version)
        assertMessageNamesFileAndRecovery(path, failure, "invalid version 0")
        assertUnchanged(path, before)
    }

    /**
     * 版本表的內容無效時拒絕，檔案內容與日誌模式都不變。版本表改成沒有約束的表，才能寫進正式結構會擋下的內容。
     */
    @Test
    fun `invalid version rows are refused`() {
        val cases = listOf(
            "" to "expected one version row, found 0",
            "(1, 1), (1, 1)" to "expected one version row, found 2",
            "(2, 1)" to "the version row has id 2 instead of 1",
            "(1, 1.5)" to "the version 1.5 is not an integer",
            "(1, '1')" to "the version 1 is not an integer",
            "(1, 2147483648)" to "the version 2147483648 is out of range",
        )
        cases.forEach { (rows, reason) ->
            val path = newPath()
            SqliteHistoryStore.open(path).close()
            execute(path, "DROP TABLE history_schema_version")
            execute(path, "CREATE TABLE history_schema_version (id, version)")
            if (rows.isNotEmpty()) execute(path, "INSERT INTO history_schema_version (id, version) VALUES $rows")
            useRollbackJournal(path)
            val before = Files.readAllBytes(path)

            val failure = assertFailsWith<IllegalStateException>(rows) {
                SqliteHistoryStore.open(path, chain(currentVersion = 2, 1 to { _ -> throw AssertionError("No step may run") }))
            }

            assertMessageNamesFileAndRecovery(path, failure, reason)
            assertUnchanged(path, before)
        }
    }

    /** 目前版本的資料庫缺少表時，在要求 WAL 之前拒絕，檔案內容與日誌模式都不變。 */
    @Test
    fun `a current database with a missing table is refused before write-ahead logging`() {
        val path = newPath()
        SqliteHistoryStore.open(path).close()
        execute(path, "DROP TABLE history_gap")
        useRollbackJournal(path)
        val before = Files.readAllBytes(path)

        val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }

        assertMessageNamesFileAndRecovery(path, failure, "is missing required tables: history_gap")
        assertUnchanged(path, before)
    }

    /** 結構不完整的資料庫在寫入之前拒絕：說明檔案、缺少的內容與處理方式，檔案不變。 */
    @Test
    fun `incomplete structures are refused with the file and what is missing`() {
        val cases = listOf(
            "ALTER TABLE history_gap RENAME COLUMN match_id TO other_id" to "is missing required columns of history_gap: match_id",
            "DROP TABLE history_schema_version" to "is missing required tables: history_schema_version",
            "ALTER TABLE history_schema_version RENAME COLUMN version TO other_version" to "the version table has columns [id, other_version]",
        )
        cases.forEach { (change, reason) ->
            val path = newPath()
            SqliteHistoryStore.open(path).close()
            execute(path, change)
            useRollbackJournal(path)
            val before = Files.readAllBytes(path)

            val failure = assertFailsWith<IllegalStateException>(change) { SqliteHistoryStore.open(path) }

            assertMessageNamesFileAndRecovery(path, failure, reason)
            assertUnchanged(path, before)
        }
    }

    /** 讀得到但沒通過完整性檢查的資料庫，不執行任何升級步驟就拒絕，檔案不變。 */
    @Test
    fun `a readable database that fails its integrity check is refused before any step`() {
        val path = newPath()
        SqliteHistoryStore.open(path).close()
        connect(path).use { connection ->
            connection.createStatement().use { statement ->
                // 內容有 null 的欄位事後宣告成不可為 null：每一列都還讀得到，完整性檢查會回報。
                statement.executeUpdate("CREATE TABLE damaged (value)")
                statement.executeUpdate("INSERT INTO damaged (value) VALUES (NULL)")
                statement.execute("PRAGMA writable_schema = ON")
                statement.executeUpdate("UPDATE sqlite_master SET sql = 'CREATE TABLE damaged (value NOT NULL)' WHERE name = 'damaged'")
            }
        }
        useRollbackJournal(path)
        val before = Files.readAllBytes(path)

        val failure = assertFailsWith<IllegalStateException> {
            SqliteHistoryStore.open(path, chain(currentVersion = 2, 1 to { _ -> throw AssertionError("No step may run") }))
        }

        assertMessageNamesFileAndRecovery(path, failure, "failed its integrity check: NULL value in damaged.value")
        assertUnchanged(path, before)
    }

    /** 不是 SQLite 資料庫的檔案在完整性檢查中途就失敗，仍說明檔案位置與處理方式，保留原始例外與檔案。 */
    @Test
    fun `a file that is not a database is refused with its path and what to do`() {
        val path = newPath()
        Files.createDirectories(path.parent)
        val content = "This is not a database. ".repeat(100).toByteArray()
        Files.write(path, content)

        val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }

        assertMessageNamesFileAndRecovery(path, failure, "is damaged or is not a history database")
        assertIs<SQLException>(failure.cause)
        assertContentEquals(content, Files.readAllBytes(path))
    }

    /** 檔案無法開啟但不是內容的問題時，說明要檢查什麼，不叫玩家移走檔案。 */
    @Test
    fun `a database that cannot be opened names its path and what to check`() {
        val path = newPath()
        Files.createDirectories(path)

        val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }

        val message = failure.message.orEmpty()
        assertTrue(message.contains(path.toAbsolutePath().normalize().toString()) && message.contains("are writable"), message)
        assertFalse(message.contains("move the file away", ignoreCase = true), message)
        assertIs<SQLException>(failure.cause)
    }

    /** 資料夾的位置被檔案占用而無法建立時，同樣說明資料庫位置與要檢查什麼。 */
    @Test
    fun `a folder that cannot be created names the database path and what to check`() {
        val folder = newPath()
        Files.createFile(folder)
        val path = folder.resolve("history.sqlite")

        val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }

        val message = failure.message.orEmpty()
        assertTrue(message.contains(path.toAbsolutePath().normalize().toString()) && message.contains("are writable"), message)
        assertIs<IOException>(failure.cause)
    }

    /** 升級在取得寫入鎖之後重新讀取版本：開啟檢查之後另一個連線已升級時，不再執行任何一步。 */
    @Test
    fun `the upgrade rereads the version under the write lock`() {
        val path = newPath()
        SqliteHistoryStore.open(path).close()
        val migrations = chain(currentVersion = 2, 1 to { _ -> throw AssertionError("No step may run") })

        connect(path).use { connection ->
            assertEquals(1, connection.readHistorySchemaVersion(path))
            execute(path, "UPDATE history_schema_version SET version = 2")
            migrations.upgrade(connection, path)
        }

        assertEquals(2, storedVersion(path))
    }

    /** 同時開啟同一個新檔時只建立一次結構，每次開啟都成功。 */
    @Test
    fun `concurrent opens of a new file create its schema once`() = runBlocking {
        val path = newPath()

        val stores = List(OPENERS) { async(Dispatchers.IO) { runCatching { SqliteHistoryStore.open(path) } } }.awaitAll()
        stores.forEach { result -> result.getOrNull()?.close() }

        stores.forEach { it.getOrThrow() }
        assertEquals(listOf(SqliteHistoryStore.SCHEMA_VERSION.toLong()), query(path, "SELECT version FROM history_schema_version"))
    }

    /** 一次開啟正在升級時，同一個程序內的另一次開啟等在開啟鎖上，之後看到已升級的檔案，不再升級。 */
    @Test
    fun `a second open waits on the open lock while an upgrade runs`() {
        val path = newPath()
        SqliteHistoryStore.open(path).close()
        val stepEntered = CountDownLatch(1)
        val releaseStep = CountDownLatch(1)
        val runs = AtomicInteger()
        val migrations = chain(
            currentVersion = 2,
            1 to { _ ->
                runs.incrementAndGet()
                stepEntered.countDown()
                check(releaseStep.await(WATCHDOG.inWholeSeconds, TimeUnit.SECONDS)) { "The test never released the step" }
            },
        )
        val results = List(2) { AtomicReference<Result<Unit>>() }
        val openers = mutableListOf<Thread>()

        try {
            openers += thread(name = "history-open-first") { results[0].set(runCatching { SqliteHistoryStore.open(path, migrations).close() }) }
            check(stepEntered.await(WATCHDOG.inWholeSeconds, TimeUnit.SECONDS)) { "The upgrade step never started" }
            openers += thread(name = "history-open-second") { results[1].set(runCatching { SqliteHistoryStore.open(path, migrations).close() }) }
            awaitBlockedOnOpenLock(openers[1])
        } finally {
            releaseStep.countDown()
            openers.forEach { it.join(WATCHDOG.inWholeMilliseconds) }
        }

        results.forEach { result -> assertTrue(checkNotNull(result.get()) { "An open did not finish" }.isSuccess, result.get().toString()) }
        assertEquals(1, runs.get())
        assertEquals(2, storedVersion(path))
    }

    /** 測試鏈中故意失敗的一步。 */
    private class StepFailure : RuntimeException("Upgrade step failed")

    /**
     * 建立測試用的升級鏈。
     *
     * @param currentVersion 目前版本。
     * @param steps 來源版本與該步驟。
     * @return 升級鏈。
     */
    private fun chain(currentVersion: Int, vararg steps: Pair<Int, (SqlDriver) -> Unit>): ConsecutiveMigrations<SqlDriver> = ConsecutiveMigrations(
        formatName = HISTORY_DATABASE_FORMAT,
        currentVersion = currentVersion,
        steps = steps.associate { (source, step) -> source to { driver: SqlDriver -> driver.also(step) } },
    )

    /**
     * 在升級的連線上執行一句不帶參數的 SQL。
     *
     * @param sql 要執行的語句。
     */
    private fun SqlDriver.run(sql: String) {
        execute(identifier = null, sql = sql, parameters = 0)
    }

    /**
     * 使用資料庫後一定關閉。
     *
     * @param block 使用資料庫的動作。
     * @return [block] 的結果。
     */
    private inline fun <T> SqliteHistoryStore.use(block: (SqliteHistoryStore) -> T): T = try {
        block(this)
    } finally {
        close()
    }

    /**
     * 等到 [opener] 停在開啟鎖上。
     *
     * @param opener 正在開啟資料庫的執行緒。
     */
    private fun awaitBlockedOnOpenLock(opener: Thread) {
        val threads = ManagementFactory.getThreadMXBean()
        val lockIdentity = System.identityHashCode(SqliteHistoryStore.openLock)
        val deadline = TimeSource.Monotonic.markNow() + WATCHDOG
        while (true) {
            val info = threads.getThreadInfo(opener.id)
            if (opener.state == Thread.State.BLOCKED && info?.lockInfo?.identityHashCode == lockIdentity) return
            if (!opener.isAlive) fail("The second open finished without waiting for the first one")
            if (deadline.hasPassedNow()) fail("The second open never waited on the open lock")
            Thread.onSpinWait()
        }
    }

    /**
     * 確認錯誤訊息說明檔案位置、原因與處理方式。
     *
     * @param path 資料庫檔案位置。
     * @param failure 開啟失敗的錯誤。
     * @param cause 訊息應包含的原因。
     */
    private fun assertMessageNamesFileAndRecovery(path: Path, failure: Throwable, cause: String) {
        val message = failure.message.orEmpty()
        assertTrue(message.contains(path.toAbsolutePath().normalize().toString()), message)
        assertTrue(message.contains(cause), message)
        assertTrue(message.contains("The file is left unchanged.") && message.contains("move the file away", ignoreCase = true), message)
    }

    /**
     * 確認檔案內容與日誌模式都沒有變。
     *
     * @param path 資料庫檔案位置。
     * @param before 開啟前的檔案內容。
     */
    private fun assertUnchanged(path: Path, before: ByteArray) {
        assertContentEquals(before, Files.readAllBytes(path))
        assertEquals("delete", journalMode(path))
        assertNull(listOf("-wal", "-shm", "-journal").map { Path.of("$path$it") }.firstOrNull(Files::exists))
    }

    /**
     * 新的資料庫檔案位置，檔案尚不存在。
     *
     * @return 檔案位置。
     */
    private fun newPath(): Path = createTempDirectory("mahjongcraft-history-upgrade-").resolve("history.sqlite")

    /**
     * 開啟一條自動提交的連線。
     *
     * @param path 資料庫檔案位置。
     * @return 連線。
     */
    private fun connect(path: Path): Connection = DriverManager.getConnection("jdbc:sqlite:$path")

    /**
     * 在另一條連線執行一句 SQL。
     *
     * @param path 資料庫檔案位置。
     * @param sql 要執行的語句。
     */
    private fun execute(path: Path, sql: String) {
        connect(path).use { connection -> connection.createStatement().use { it.executeUpdate(sql) } }
    }

    /**
     * 讀出查詢每一列的值。
     *
     * @param path 資料庫檔案位置。
     * @param sql 查詢。
     * @param read 讀出一列的值。
     * @return 每一列的值。
     */
    private fun <T> query(path: Path, sql: String, read: (ResultSet) -> T): List<T> = connect(path).use { connection ->
        connection.createStatement().use { statement ->
            statement.executeQuery(sql).use { rows -> buildList { while (rows.next()) add(read(rows)) } }
        }
    }

    /**
     * 讀出查詢每一列第一欄的整數。
     *
     * @param path 資料庫檔案位置。
     * @param sql 查詢。
     * @return 每一列的值。
     */
    private fun query(path: Path, sql: String): List<Long> = query(path, sql) { it.getLong(1) }

    /**
     * 讀出版本列記錄的版本。
     *
     * @param path 資料庫檔案位置。
     * @return 記錄的版本。
     */
    private fun storedVersion(path: Path): Int = query(path, "SELECT version FROM history_schema_version").single().toInt()

    /**
     * 列出資料庫的表。
     *
     * @param path 資料庫檔案位置。
     * @return 表名。
     */
    private fun tableNames(path: Path): Set<String> = query(path, "SELECT name FROM sqlite_master WHERE type = 'table'") { it.getString(1) }.toSet()

    /**
     * 把資料庫改回一般的回滾日誌，讓讀取不會留下 WAL，檔案內容可以逐位元組比對。
     *
     * @param path 已關閉的資料庫檔案位置。
     */
    private fun useRollbackJournal(path: Path) {
        check(query(path, "PRAGMA journal_mode = DELETE") { it.getString(1) } == listOf("delete")) { "The test database must leave WAL mode" }
    }

    /**
     * 讀出資料庫的日誌模式。
     *
     * @param path 資料庫檔案位置。
     * @return 日誌模式。
     */
    private fun journalMode(path: Path): String = query(path, "PRAGMA journal_mode") { it.getString(1) }.single()

    /**
     * 描述資料庫的結構、版本列與資料庫設定（不含日誌模式）。
     *
     * @param path 資料庫檔案位置。
     * @return 可比對的描述。
     */
    private fun structure(path: Path): List<String> = query(path, "SELECT type, name, tbl_name, sql FROM sqlite_master ORDER BY type, name") { rows ->
        (1..4).joinToString(" | ") { rows.getString(it).orEmpty() }
    } +
        query(path, "PRAGMA auto_vacuum") { "auto_vacuum = ${it.getString(1)}" } +
        query(path, "SELECT id, version FROM history_schema_version") { "version row ${it.getLong(1)} = ${it.getLong(2)}" }

    private companion object {
        /** 同時開啟的次數。 */
        const val OPENERS = 4

        /** 等待另一個執行緒時最長等待的時間，只在測試卡住時用到。 */
        val WATCHDOG = 30.seconds

        /** 升級前後都應留著的待寫事件。 */
        val PENDING = PendingHistoryRecord(
            matchId = "00000000-0000-4000-8000-000000000001",
            sequence = 1,
            roundNumber = 1,
            occurredAtEpochMillis = 1234L,
            payloadVersion = 1,
            payload = "{\"first\":true}",
        )
    }
}
