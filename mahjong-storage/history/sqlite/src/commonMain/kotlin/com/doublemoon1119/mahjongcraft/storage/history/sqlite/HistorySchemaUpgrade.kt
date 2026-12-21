package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveSteps
import com.doublemoon1119.mahjongcraft.format.persistence.version.InvalidPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.version.MissingPersistenceMigrationException
import com.doublemoon1119.mahjongcraft.format.persistence.version.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.version.UnsupportedPersistenceSchemaVersionException

/** 歷史資料庫在升級鏈與錯誤訊息中的格式名稱。 */
internal const val HISTORY_DATABASE_FORMAT: String = "history database"

/** 升級資料庫的一步：以目前連線把結構從一個版本改成下一個版本。 */
internal typealias HistorySchemaStep = suspend (SqlDriver) -> Unit

/** 歷史資料庫結構的升級步驟。 */
internal typealias HistorySchemaMigrations = ConsecutiveSteps<HistorySchemaStep>

/**
 * 歷史資料庫結構的升級鏈。每一步在升級交易中，以只能執行單一語句的 [SqlDriver] 把資料庫從一個版本改成下一個版本。
 *
 * 新增一步時：
 * - `.sq` 檔改成新版本的結構，[SqliteHistoryStore.SCHEMA_VERSION] 加一；
 * - 這一步把上一版的資料庫改成與新建資料庫相同的結構，並保留既有資料；不結束或另開交易，也不改動版本表；
 * - 以上一版程式寫出的資料庫測試這一步，確認升級後的結構與新建的相同。
 */
internal val historySchemaMigrations: HistorySchemaMigrations = HistorySchemaMigrations(
    formatName = HISTORY_DATABASE_FORMAT,
    currentVersion = SqliteHistoryStore.SCHEMA_VERSION,
)

/**
 * 讀取版本表唯一的一列。只讀取，不寫入。
 *
 * @param location 資料庫位置，寫進錯誤訊息。
 * @return 資料庫記錄的版本；沒有版本表時為 null。
 * @throws IllegalStateException 版本表缺少欄位、不是只有編號 1 的一列，或版本不是 32 位元整數時。訊息含資料庫位置、原因與處理方式。
 */
internal suspend fun SqlDriver.readHistorySchemaVersion(location: String): Int? {
    val hasTable = readRows("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'history_schema_version'") { true }.isNotEmpty()
    if (!hasTable) return null
    val columns = readTableColumns("history_schema_version").map { it.name }.toSet()
    if (!columns.containsAll(setOf("id", "version"))) throw invalidVersionInformation(location, "the version table has columns ${columns.sorted()}")
    // 存放型別由 SQLite 判斷，再以文字讀出：各平台的連線讀取整數以外的內容時結果不同。
    val rows = readRows("SELECT typeof(id), CAST(id AS TEXT), typeof(version), CAST(version AS TEXT) FROM history_schema_version") { row ->
        StoredVersionRow(idType = row.getString(0), id = row.getString(1), versionType = row.getString(2), version = row.getString(3))
    }
    val row = rows.singleOrNull() ?: throw invalidVersionInformation(location, "expected one version row, found ${rows.size}")
    if (row.idType != "integer" || row.id != "1") throw invalidVersionInformation(location, "the version row has id ${row.id} instead of 1")
    if (row.versionType != "integer") throw invalidVersionInformation(location, "the version ${row.version} is not an integer")
    return row.version?.toIntOrNull() ?: throw invalidVersionInformation(location, "the version ${row.version} is out of range")
}

/**
 * 確認既有資料庫的版本能由這個版本的程式直接讀取或升級。不執行任何一步，也不寫入資料庫。
 *
 * @param location 資料庫位置，寫進錯誤訊息。
 * @param version 資料庫記錄的版本。
 * @throws IllegalStateException 版本較新、無效，或升級鏈中間缺少一步時。訊息含資料庫位置、原因與處理方式，原因保留原本的
 *   [PersistenceVersionException]。
 */
internal fun HistorySchemaMigrations.requireUpgradable(location: String, version: Int) {
    try {
        preflight(version)
    } catch (failure: PersistenceVersionException) {
        throw IllegalStateException(describeUnusable(location, failure), failure)
    }
}

/**
 * 在一個交易中把既有資料庫升級到目前版本。
 *
 * - 取得寫入鎖之後重新讀取版本，另一個連線已先升級時不重做。
 * - 依序執行每一步，把版本列改成目前版本，再以 [readHistorySchemaVersion] 的檢查重新讀取版本並確認結構符合目前版本，
 *   全部成功才提交。
 * - 任何一步或結構檢查失敗時整個交易回滾，資料庫維持原本的版本與內容。
 *
 * @param connection 沒有進行中交易的連線。
 * @param location 資料庫位置，寫進錯誤訊息。
 * @param beginWrite 開始寫入交易的語句。
 * @throws IllegalStateException 版本無法升級或升級後的結構不符時。
 */
internal suspend fun HistorySchemaMigrations.upgrade(connection: SqlDriver, location: String, beginWrite: String): Unit = connection.inTransaction(beginWrite) {
    val version = connection.readHistorySchemaVersion(location) ?: throw invalidVersionInformation(location, "it has no version table")
    requireUpgradable(location, version)
    if (version != currentVersion) {
        stepsFrom(version).forEach { step -> step(connection) }
        val updated = connection.execute(identifier = null, sql = "UPDATE history_schema_version SET version = ? WHERE id = 1", parameters = 1) {
            bindLong(0, currentVersion.toLong())
        }.await()
        check(updated == 1L) { "History database has invalid schema metadata" }
        check(connection.readHistorySchemaVersion(location) == currentVersion) { "History database has invalid schema metadata" }
        connection.requireCurrentSchemaShape(location)
    }
}

/**
 * 確認資料庫有目前版本所需的每張表與欄位。只讀取，不寫入。
 *
 * 只檢查表與欄位是否存在，以及對局的維度欄位可以是 null；不比對型別、索引或約束。
 *
 * @param location 資料庫位置，寫進錯誤訊息。
 * @throws IllegalStateException 缺少表、欄位，或維度欄位不能是 null 時。訊息含資料庫位置、原因與處理方式。
 */
internal suspend fun SqlDriver.requireCurrentSchemaShape(location: String) {
    val present = readRows("SELECT name FROM sqlite_master WHERE type = 'table'") { it.getString(0) }.toSet()
    val missingTables = historySchemaV1Columns.keys.filterNot { it in present }.sorted()
    if (missingTables.isNotEmpty()) throw unusableHistoryDatabase(location, "is missing required tables: ${missingTables.joinToString(", ")}")
    historySchemaV1Columns.forEach { (table, requiredColumns) ->
        val columns = readTableColumns(table)
        val missingColumns = (requiredColumns - columns.map { it.name }.toSet()).sorted()
        if (missingColumns.isNotEmpty()) throw unusableHistoryDatabase(location, "is missing required columns of $table: ${missingColumns.joinToString(", ")}")
        if (table == "history_match" && columns.none { it.name == "dimension_id" && it.nullable }) {
            throw unusableHistoryDatabase(location, "requires a dimension for every match")
        }
    }
}

/**
 * 讀取一張表的欄位。
 *
 * @param table 固定的表名稱。
 * @return 依定義順序排列的欄位。
 */
private suspend fun SqlDriver.readTableColumns(table: String): List<TableColumn> = readRows("PRAGMA table_info('$table')") { row ->
    TableColumn(name = checkNotNull(row.getString(1)), nullable = row.getLong(3) == 0L)
}

/**
 * 一張表的一個欄位。
 *
 * @property name 欄位名稱。
 * @property nullable 是否可以是 null。
 */
private class TableColumn(val name: String, val nullable: Boolean)

/**
 * 版本表的一列。值以文字表示，NULL 為 null。
 *
 * @property idType 編號的 SQLite 存放型別。
 * @property id 編號。
 * @property versionType 版本的 SQLite 存放型別。
 * @property version 版本。
 */
private class StoredVersionRow(val idType: String?, val id: String?, val versionType: String?, val version: String?)

/**
 * 說明資料庫為什麼無法使用，以及玩家可以怎麼處理。
 *
 * @param location 資料庫位置。
 * @param failure 版本檢查的結果。
 * @return 錯誤訊息。
 */
private fun describeUnusable(location: String, failure: PersistenceVersionException): String = when (failure) {
    is UnsupportedPersistenceSchemaVersionException ->
        "History database $location was written by a newer MahjongCraft (version ${failure.version}; this MahjongCraft reads up to " +
            "version ${failure.currentVersion}). The file is left unchanged. Use a newer MahjongCraft, or move the file away " +
            "to start a new history database."
    is MissingPersistenceMigrationException ->
        "History database $location cannot be upgraded by this MahjongCraft (no upgrade from version ${failure.sourceVersion} " +
            "to ${failure.targetVersion}). The file is left unchanged. Use a MahjongCraft that can upgrade it, or move the " +
            "file away to start a new history database."
    is InvalidPersistenceSchemaVersionException ->
        "History database $location records an invalid version ${failure.version}. The file is left unchanged. Move the file " +
            "away to start a new history database."
    else -> "History database $location cannot be used: ${failure.message}. The file is left unchanged."
}

/**
 * 版本表內容無效時的錯誤。
 *
 * @param location 資料庫位置。
 * @param reason 無效的原因。
 * @return 含資料庫位置、原因與處理方式的錯誤。
 */
private fun invalidVersionInformation(location: String, reason: String): IllegalStateException = unusableHistoryDatabase(location, "has invalid version information: $reason")

/**
 * 既有資料庫無法使用，而且換一個版本的 MahjongCraft 也不會改善時的錯誤。
 *
 * @param location 資料庫位置。
 * @param problem 接在位置之後的問題敘述。
 * @param cause 原始例外。沒有時為 null。
 * @return 含資料庫位置、原因與處理方式的錯誤。
 */
internal fun unusableHistoryDatabase(location: String, problem: String, cause: Throwable? = null): IllegalStateException = IllegalStateException(
    "History database $location $problem. The file is left unchanged. Move the file away to start a new history database.",
    cause,
)

/**
 * 把開啟資料庫時 SQLite 回報的失敗轉成玩家能處理的錯誤。
 *
 * - 檔案損壞或不是 SQLite 資料庫：同 [unusableHistoryDatabase]，請玩家移走檔案。
 * - 其他失敗，例如沒有寫入權限、磁碟已滿或檔案被占用：同 [blockedHistoryDatabase]，檔案本身沒有問題，不請玩家移走。
 *
 * @param location 資料庫位置。
 * @param failure SQLite 回報的失敗。
 * @return 含資料庫位置、原因與處理方式的錯誤，原因保留 [failure]。
 */
internal fun historyDatabaseOpenFailure(location: String, failure: SqliteFailureException): IllegalStateException = if (failure.isDamaged) {
    unusableHistoryDatabase(location, "is damaged or is not a history database", failure)
} else {
    blockedHistoryDatabase(location, failure.message ?: "SQLite error ${failure.primaryCode}", failure)
}

/**
 * 資料庫檔案本身沒有問題，但目前的環境不能使用它時的錯誤。
 *
 * @param location 資料庫位置。
 * @param problem 問題敘述。
 * @param cause 原始例外。沒有時為 null。
 * @return 含資料庫位置、原因與處理方式的錯誤。
 */
internal fun blockedHistoryDatabase(location: String, problem: String, cause: Throwable?): IllegalStateException = IllegalStateException(
    "History database $location could not be opened: $problem. Check that the file and its folder are writable, that the disk has " +
        "free space and that no other program is using the file, then open the world again.",
    cause,
)
