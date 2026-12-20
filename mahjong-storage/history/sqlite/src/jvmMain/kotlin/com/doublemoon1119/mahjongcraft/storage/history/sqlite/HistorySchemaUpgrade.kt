package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.format.persistence.migration.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.InvalidPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.MissingPersistenceMigrationException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.migration.UnsupportedPersistenceSchemaVersionException
import java.nio.file.Path
import java.sql.Connection

/** 歷史資料庫在升級鏈與錯誤訊息中的格式名稱。 */
internal const val HISTORY_DATABASE_FORMAT: String = "history database"

/**
 * 歷史資料庫結構的升級鏈。每一步在升級交易中，以只能執行單一語句的 [SqlDriver] 把資料庫從一個版本改成下一個版本。
 *
 * 新增一步時：
 * - `.sq` 檔改成新版本的結構，[SqliteHistoryStore.SCHEMA_VERSION] 加一；
 * - 這一步把上一版的資料庫改成與新建資料庫相同的結構，並保留既有資料；不結束或另開交易，也不改動版本表；
 * - 以上一版程式寫出的資料庫測試這一步，確認升級後的結構與新建的相同。
 */
internal val historySchemaMigrations: ConsecutiveMigrations<SqlDriver> = ConsecutiveMigrations(
    formatName = HISTORY_DATABASE_FORMAT,
    currentVersion = SqliteHistoryStore.SCHEMA_VERSION,
)

/**
 * 讀取版本表唯一的一列。只讀取，不寫入。
 *
 * @param path 資料庫檔案位置，寫進錯誤訊息。
 * @return 資料庫記錄的版本；沒有版本表時為 null。
 * @throws IllegalStateException 版本表不是只有編號 1 的一列，或版本不是 32 位元整數時。訊息含檔案位置、原因與處理方式。
 */
internal fun Connection.readHistorySchemaVersion(path: Path): Int? = createStatement().use { statement ->
    val hasTable = statement.executeQuery(
        "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'history_schema_version'",
    ).use { it.next() }
    if (!hasTable) return@use null
    val rows = mutableListOf<Pair<Any?, Any?>>()
    statement.executeQuery("SELECT id, version FROM history_schema_version").use { result ->
        while (result.next()) rows += result.getObject(1) to result.getObject(2)
    }
    val (id, version) = rows.singleOrNull() ?: throw invalidVersionRow(path, "expected one version row, found ${rows.size}")
    if (!id.isStoredInteger(1L)) throw invalidVersionRow(path, "the version row has id $id instead of 1")
    if (version !is Int && version !is Long) throw invalidVersionRow(path, "the version $version is not an integer")
    val value = (version as Number).toLong()
    if (value !in Int.MIN_VALUE..Int.MAX_VALUE) throw invalidVersionRow(path, "the version $value is out of range")
    value.toInt()
}

/**
 * 確認既有資料庫的版本能由這個版本的程式直接讀取或升級。不執行任何一步，也不寫入資料庫。
 *
 * @param path 資料庫檔案位置，寫進錯誤訊息。
 * @param version 資料庫記錄的版本。
 * @throws IllegalStateException 版本較新、無效，或升級鏈中間缺少一步時。訊息含檔案位置、原因與處理方式，原因保留原本的
 *   [PersistenceVersionException]。
 */
internal fun ConsecutiveMigrations<SqlDriver>.requireUpgradable(path: Path, version: Int) {
    try {
        preflight(version)
    } catch (failure: PersistenceVersionException) {
        throw IllegalStateException(describeUnusable(path, failure), failure)
    }
}

/**
 * 在一個交易中把既有資料庫升級到目前版本。
 *
 * - 以 `BEGIN IMMEDIATE` 取得寫入鎖之後重新讀取版本，另一個連線已先升級時不重做。
 * - 依序執行每一步，把版本列改成目前版本，再以 [readHistorySchemaVersion] 的檢查重新讀取版本並確認結構符合目前版本，
 *   全部成功才提交。
 * - 任何一步或結構檢查失敗時整個交易回滾，資料庫維持原本的版本與內容。
 *
 * @param connection 自動提交模式下、沒有進行中交易的連線。
 * @param path 資料庫檔案位置，寫進錯誤訊息。
 * @throws IllegalStateException 版本無法升級或升級後的結構不符時。
 */
internal fun ConsecutiveMigrations<SqlDriver>.upgrade(connection: Connection, path: Path) {
    check(connection.autoCommit) { "History database upgrade must start outside a transaction" }
    connection.createStatement().use { it.execute("BEGIN IMMEDIATE") }
    try {
        val version = connection.readHistorySchemaVersion(path) ?: error("History database has invalid schema metadata")
        requireUpgradable(path, version)
        if (version != currentVersion) {
            migrate(version, StoreConnectionDriver { connection })
            connection.prepareStatement("UPDATE history_schema_version SET version = ? WHERE id = 1").use { update ->
                update.setInt(1, currentVersion)
                check(update.executeUpdate() == 1) { "History database has invalid schema metadata" }
            }
            check(connection.readHistorySchemaVersion(path) == currentVersion) { "History database has invalid schema metadata" }
            connection.requireCurrentSchemaShape()
        }
        connection.createStatement().use { it.execute("COMMIT") }
    } catch (failure: Throwable) {
        try {
            connection.createStatement().use { it.execute("ROLLBACK") }
        } catch (rollbackFailure: Exception) {
            failure.addSuppressed(rollbackFailure)
        }
        throw failure
    }
}

/**
 * 確認資料庫有目前版本所需的每張表與欄位。只讀取，不寫入。
 *
 * 只檢查表與欄位是否存在，以及對局的維度欄位可以是 null；不比對型別、索引或約束。
 *
 * @throws IllegalStateException 缺少表、欄位，或維度欄位不能是 null 時。
 */
internal fun Connection.requireCurrentSchemaShape() {
    createStatement().use { statement ->
        val present = mutableSetOf<String>()
        statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { result ->
            while (result.next()) present += result.getString(1)
        }
        val missingTables = historySchemaV1Columns.keys.filterNot { it in present }.sorted()
        check(missingTables.isEmpty()) {
            "History database is missing required schema tables: ${missingTables.joinToString(", ")}"
        }
        historySchemaV1Columns.forEach { (table, requiredColumns) ->
            val columns = mutableSetOf<String>()
            var dimensionIsNullable = false
            statement.executeQuery("PRAGMA table_info('$table')").use { result ->
                while (result.next()) {
                    val name = result.getString("name")
                    columns += name
                    if (table == "history_match" && name == "dimension_id") {
                        dimensionIsNullable = result.getInt("notnull") == 0
                    }
                }
            }
            check(columns.containsAll(requiredColumns)) { "History database is missing required schema columns" }
            if (table == "history_match") {
                check(dimensionIsNullable) { "History database has an incompatible dimension column" }
            }
        }
    }
}

/**
 * 說明資料庫為什麼無法使用，以及玩家可以怎麼處理。
 *
 * @param path 資料庫檔案位置。
 * @param failure 版本檢查的結果。
 * @return 錯誤訊息。
 */
private fun describeUnusable(path: Path, failure: PersistenceVersionException): String = when (failure) {
    is UnsupportedPersistenceSchemaVersionException ->
        "History database $path was written by a newer MahjongCraft (version ${failure.version}; this MahjongCraft reads up to " +
            "version ${failure.currentVersion}). The file is left unchanged. Use a newer MahjongCraft, or move the file away " +
            "to start a new history database."
    is MissingPersistenceMigrationException ->
        "History database $path cannot be upgraded by this MahjongCraft (no upgrade from version ${failure.sourceVersion} " +
            "to ${failure.targetVersion}). The file is left unchanged. Use a MahjongCraft that can upgrade it, or move the " +
            "file away to start a new history database."
    is InvalidPersistenceSchemaVersionException ->
        "History database $path records an invalid version ${failure.version}. The file is left unchanged. Move the file " +
            "away to start a new history database."
    else -> "History database $path cannot be used: ${failure.message}. The file is left unchanged."
}

/**
 * 版本表內容無效時的錯誤。
 *
 * @param path 資料庫檔案位置。
 * @param reason 無效的原因。
 * @return 含檔案位置、原因與處理方式的錯誤。
 */
private fun invalidVersionRow(path: Path, reason: String): IllegalStateException = IllegalStateException(
    "History database $path has invalid version information: $reason. The file is left unchanged. Move the file away " +
        "to start a new history database.",
)

/**
 * 判斷資料庫讀出的值是否為指定的整數。
 *
 * @param expected 預期的整數。
 * @return 是整數且等於 [expected] 時為 `true`。
 */
private fun Any?.isStoredInteger(expected: Long): Boolean = (this is Int || this is Long) && (this as Number).toLong() == expected
