package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteSchema
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteSchemaMigrations
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.readTableColumns
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.db.HistoryDatabase

/** 歷史資料庫在升級鏈與錯誤訊息中的格式名稱。 */
internal const val HISTORY_DATABASE_FORMAT: String = "history database"

/**
 * 歷史資料庫結構的升級鏈。
 *
 * 新增一步時：
 * - `.sq` 檔改成新版本的結構，[SqliteHistoryStore.SCHEMA_VERSION] 加一；
 * - 這一步把上一版的資料庫改成與新建資料庫相同的結構，並保留既有資料；
 * - 以上一版程式寫出的資料庫測試這一步，確認升級後的結構與新建的相同。
 */
internal val historySchemaMigrations: SqliteSchemaMigrations = SqliteSchemaMigrations(
    formatName = HISTORY_DATABASE_FORMAT,
    currentVersion = SqliteHistoryStore.SCHEMA_VERSION,
)

/**
 * 歷史資料庫的結構。
 *
 * @param migrations 升級鏈；新建的資料庫記錄它的目前版本。
 * @return 開啟歷史資料庫使用的結構。
 */
internal fun historySchema(migrations: SqliteSchemaMigrations): SqliteSchema<HistoryDatabase> = SqliteSchema(
    migrations = migrations,
    versionTable = "history_schema_version",
    requiredColumns = historySchemaV1Columns,
    create = { connection -> HistoryDatabase.Schema.create(connection).await() },
    queries = { connection -> HistoryDatabase(connection) },
    findProblem = { connection ->
        val dimensionIsOptional = connection.readTableColumns("history_match").any { it.name == "dimension_id" && it.nullable }
        if (dimensionIsOptional) null else "requires a dimension for every match"
    },
)

/**
 * schema v1 每張資料表必須有的欄位，開啟既有檔案時用來確認檔案的結構。
 *
 * 資料表本身由 SQLDelight 的 `.sq` 檔定義；這裡只列出開啟時檢查的名稱。
 */
internal val historySchemaV1Columns: Map<String, List<String>> = mapOf(
    "history_schema_version" to listOf("id", "version"),
    "history_match" to listOf(
        "match_id",
        "table_id",
        "rule_id",
        "dimension_id",
        "status",
        "started_at_epoch_millis",
        "ended_at_epoch_millis",
    ),
    "history_participant" to listOf("match_id", "seat_index", "player_id", "ai_strategy_id", "character_appearance"),
    "history_round" to listOf("match_id", "round_number", "started_at_epoch_millis", "ended_at_epoch_millis"),
    "history_pending_event" to listOf(
        "match_id",
        "sequence",
        "round_number",
        "occurred_at_epoch_millis",
        "payload_version",
        "payload",
    ),
    "history_replay" to listOf("match_id", "format_version", "created_at_epoch_millis", "payload"),
    "history_gap" to listOf("match_id", "first_missing_sequence"),
    "history_recording_stop" to listOf("match_id", "reason"),
    "history_tombstone" to listOf("match_id", "pruned_at_epoch_millis", "reason"),
    "history_terminal" to listOf("match_id", "table_id", "ended_at_epoch_millis", "completed"),
    "history_result_projection" to listOf("match_id", "duration_millis"),
    "history_participant_result" to listOf("match_id", "seat_index", "final_score", "final_rank"),
)
