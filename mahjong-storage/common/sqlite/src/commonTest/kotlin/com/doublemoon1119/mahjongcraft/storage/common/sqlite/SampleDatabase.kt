package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import kotlinx.io.files.Path

/**
 * 只有一張資料表的測試資料庫，具名查詢直接使用連線。
 *
 * @param currentVersion 結構的目前版本。
 * @param steps 各來源版本的升級步驟。
 * @return 資料庫的結構。
 */
internal fun sampleSchema(currentVersion: Int = 1, vararg steps: Pair<Int, SqliteSchemaStep>): SqliteSchema<SqlDriver> = SqliteSchema(
    migrations = SqliteSchemaMigrations(formatName = "sample database", currentVersion = currentVersion, steps = mapOf(*steps)),
    versionTable = "sample_version",
    requiredColumns = mapOf("sample_version" to listOf("id", "version"), "sample" to listOf("value")),
    create = { connection ->
        connection.run("CREATE TABLE sample_version (id INTEGER NOT NULL PRIMARY KEY, version INTEGER NOT NULL)")
        connection.run("CREATE TABLE sample (value INTEGER NOT NULL)")
    },
    queries = { connection -> connection },
)

/**
 * 開啟一個檔案的測試資料庫，不留下記錄。
 *
 * @param path 資料庫檔案位置。
 * @param schema 資料庫的結構。
 * @return 已開啟的資料庫。
 */
internal suspend fun openSample(path: Path, schema: SqliteSchema<SqlDriver> = sampleSchema()): SqliteDatabase<SqlDriver> = SqliteDatabase.open(
    connections = fileConnections(path.toString()),
    schema = schema,
    log = SilentStorageLog,
)
