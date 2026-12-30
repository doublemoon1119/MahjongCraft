package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveSteps
import com.doublemoon1119.mahjongcraft.format.persistence.version.PersistenceVersionException

/** 升級資料庫的一步：以目前連線把結構從一個版本改成下一個版本。 */
typealias SqliteSchemaStep = suspend (SqlDriver) -> Unit

/**
 * 資料庫結構的升級鏈。每一步在升級交易中，以只能執行單一語句的 [SqlDriver] 把資料庫從一個版本改成下一個版本；
 * 不結束或另開交易，也不改動版本表。
 */
typealias SqliteSchemaMigrations = ConsecutiveSteps<SqliteSchemaStep>

/**
 * 一種資料庫的結構：怎麼建立、怎麼確認，以及怎麼從舊版本升級。
 *
 * 版本記錄在 [versionTable] 編號 1 的一列。表名與欄位名稱都是固定的文字，不能來自外部。
 *
 * @param D 具名查詢的型別。
 * @property migrations 升級鏈。它的格式名稱（例如 `sample database`）寫進錯誤訊息，新建的資料庫記錄它的目前版本。
 * @property versionTable 版本表的名稱，欄位為 `id` 與 `version`。直接寫進語句，因此只能有英文字母、數字與底線。
 * @property requiredColumns 目前版本每張表必須有的欄位，包含版本表。
 * @property create 在一個交易中建立目前版本的所有表，不寫入版本。
 * @property queries 以一條連線建立具名查詢。
 * @property findProblem 欄位都存在之後再檢查一次結構，傳回接在資料庫位置之後的問題敘述；沒有問題時為 null。
 */
class SqliteSchema<D>(
    val migrations: SqliteSchemaMigrations,
    private val versionTable: String,
    private val requiredColumns: Map<String, List<String>>,
    private val create: suspend (SqlDriver) -> Unit,
    internal val queries: (SqlDriver) -> D,
    private val findProblem: suspend (SqlDriver) -> String? = { null },
) {
    init {
        require(versionTable.isNotEmpty() && versionTable.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' } && !versionTable.first().isDigit()) {
            "The version table name must be a plain identifier: $versionTable"
        }
    }

    /** 開頭大寫的格式名稱，用在錯誤訊息的句首。 */
    internal val title: String = migrations.formatName.replaceFirstChar(Char::uppercaseChar)

    /** 無法使用資料庫時的錯誤。 */
    internal val failures = SqliteDatabaseFailures(formatName = migrations.formatName, title = title)

    /**
     * 讀取版本表唯一的一列。只讀取，不寫入。
     *
     * @param connection 資料庫的連線。
     * @param location 資料庫位置，寫進錯誤訊息。
     * @return 資料庫記錄的版本；沒有版本表時為 null。
     * @throws IllegalStateException 版本表缺少欄位、不是只有編號 1 的一列，或版本不是 32 位元整數時。訊息含資料庫位置、原因與處理方式。
     */
    suspend fun readVersion(connection: SqlDriver, location: String): Int? {
        val hasTable = connection.readRows("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = '$versionTable'") { true }.isNotEmpty()
        if (!hasTable) return null
        val columns = connection.readTableColumns(versionTable).map { it.name }.toSet()
        if (!columns.containsAll(setOf("id", "version"))) throw failures.invalidVersion(location, "the version table has columns ${columns.sorted()}")
        // 存放型別由 SQLite 判斷，再以文字讀出：各平台的連線讀取整數以外的內容時結果不同。
        val rows = connection.readRows("SELECT typeof(id), CAST(id AS TEXT), typeof(version), CAST(version AS TEXT) FROM $versionTable") { row ->
            StoredVersionRow(idType = row.getString(0), id = row.getString(1), versionType = row.getString(2), version = row.getString(3))
        }
        val row = rows.singleOrNull() ?: throw failures.invalidVersion(location, "expected one version row, found ${rows.size}")
        if (row.idType != "integer" || row.id != "1") throw failures.invalidVersion(location, "the version row has id ${row.id} instead of 1")
        if (row.versionType != "integer") throw failures.invalidVersion(location, "the version ${row.version} is not an integer")
        return row.version?.toIntOrNull() ?: throw failures.invalidVersion(location, "the version ${row.version} is out of range")
    }

    /**
     * 在一個交易中把既有資料庫升級到目前版本。
     *
     * - 取得寫入鎖之後重新讀取版本，另一個連線已先升級時不重做。
     * - 依序執行每一步，把版本列改成目前版本，再以 [readVersion] 的檢查重新讀取版本並確認結構符合目前版本，全部成功才提交。
     * - 任何一步或結構檢查失敗時整個交易回滾，資料庫維持原本的版本與內容。
     *
     * @param connection 沒有進行中交易的連線。
     * @param location 資料庫位置，寫進錯誤訊息。
     * @param beginWrite 開始寫入交易的語句。
     * @throws IllegalStateException 版本無法升級或升級後的結構不符時。
     */
    suspend fun upgrade(connection: SqlDriver, location: String, beginWrite: String): Unit = connection.inTransaction(beginWrite) {
        val version = readVersion(connection, location) ?: throw failures.invalidVersion(location, "it has no version table")
        requireUpgradable(location, version)
        if (version != migrations.currentVersion) {
            migrations.stepsFrom(version).forEach { step -> step(connection) }
            val updated = connection.execute(identifier = null, sql = "UPDATE $versionTable SET version = ? WHERE id = 1", parameters = 1) {
                bindLong(0, migrations.currentVersion.toLong())
            }.await()
            check(updated == 1L && readVersion(connection, location) == migrations.currentVersion) { "$title has invalid schema metadata" }
            requireCurrentShape(connection, location)
        }
    }

    /**
     * 建立目前版本的所有表並記錄版本。在一個交易中呼叫。
     *
     * @param connection 新資料庫的連線。
     */
    internal suspend fun createCurrent(connection: SqlDriver) {
        create(connection)
        connection.execute(identifier = null, sql = "INSERT INTO $versionTable (id, version) VALUES (1, ?)", parameters = 1) {
            bindLong(0, migrations.currentVersion.toLong())
        }.await()
    }

    /**
     * 確認既有資料庫的版本能由這個版本的程式直接讀取或升級。不執行任何一步，也不寫入資料庫。
     *
     * @param location 資料庫位置，寫進錯誤訊息。
     * @param version 資料庫記錄的版本。
     * @throws IllegalStateException 版本較新、無效，或升級鏈中間缺少一步時。訊息含資料庫位置、原因與處理方式，原因保留原本的
     *   [PersistenceVersionException]。
     */
    internal fun requireUpgradable(location: String, version: Int) {
        try {
            migrations.preflight(version)
        } catch (failure: PersistenceVersionException) {
            throw failures.unsupportedVersion(location, failure)
        }
    }

    /**
     * 確認資料庫有目前版本所需的每張表與欄位。只讀取，不寫入。
     *
     * 只檢查表與欄位是否存在，以及 [findProblem]；不比對型別、索引或約束。
     *
     * @param connection 資料庫的連線。
     * @param location 資料庫位置，寫進錯誤訊息。
     * @throws IllegalStateException 結構不符時。訊息含資料庫位置、原因與處理方式。
     */
    internal suspend fun requireCurrentShape(connection: SqlDriver, location: String) {
        val present = connection.readRows("SELECT name FROM sqlite_master WHERE type = 'table'") { it.getString(0) }.toSet()
        val missingTables = requiredColumns.keys.filterNot { it in present }.sorted()
        if (missingTables.isNotEmpty()) throw failures.unusable(location, "is missing required tables: ${missingTables.joinToString(", ")}")
        requiredColumns.forEach { (table, required) ->
            val missingColumns = (required - connection.readTableColumns(table).map { it.name }.toSet()).sorted()
            if (missingColumns.isNotEmpty()) throw failures.unusable(location, "is missing required columns of $table: ${missingColumns.joinToString(", ")}")
        }
        findProblem(connection)?.let { throw failures.unusable(location, it) }
    }

    /**
     * 版本表的一列。值以文字表示，NULL 為 null。
     *
     * @property idType 編號的 SQLite 存放型別。
     * @property id 編號。
     * @property versionType 版本的 SQLite 存放型別。
     * @property version 版本。
     */
    private class StoredVersionRow(val idType: String?, val id: String?, val versionType: String?, val version: String?)
}
