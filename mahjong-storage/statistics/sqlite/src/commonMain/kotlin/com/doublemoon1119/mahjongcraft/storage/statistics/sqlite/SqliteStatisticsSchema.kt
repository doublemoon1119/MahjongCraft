package com.doublemoon1119.mahjongcraft.storage.statistics.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteSchema
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteSchemaMigrations
import com.doublemoon1119.mahjongcraft.storage.statistics.sqlite.db.StatisticsDatabase

/**
 * 對局數據資料庫結構的升級鏈。
 *
 * 新增一步時：
 * - `.sq` 檔改成新版本的結構，[SqliteMatchStatisticsStore.SCHEMA_VERSION] 加一；
 * - 這一步把上一版的資料庫改成與新建資料庫相同的結構，並保留既有資料；
 * - 以上一版程式寫出的資料庫測試這一步，確認升級後的結構與新建的相同。
 */
internal val statisticsSchemaMigrations: SqliteSchemaMigrations = SqliteSchemaMigrations(
    formatName = "statistics database",
    currentVersion = SqliteMatchStatisticsStore.SCHEMA_VERSION,
)

/**
 * 對局數據資料庫的結構。
 *
 * @param migrations 升級鏈；新建的資料庫記錄它的目前版本。
 * @return 開啟對局數據資料庫使用的結構。
 */
internal fun statisticsSchema(migrations: SqliteSchemaMigrations): SqliteSchema<StatisticsDatabase> = SqliteSchema(
    migrations = migrations,
    versionTable = "statistics_schema_version",
    requiredColumns = statisticsSchemaColumns,
    create = { connection -> StatisticsDatabase.Schema.create(connection).await() },
    queries = { connection -> StatisticsDatabase(connection) },
)

/** 每張資料表必須有的欄位，開啟既有檔案時用來確認檔案的結構。資料表本身由 `.sq` 檔定義。 */
private val statisticsSchemaColumns: Map<String, List<String>> = mapOf(
    "statistics_schema_version" to listOf("id", "version"),
    "statistics_player" to listOf("player_id", "is_public"),
    "statistics_pinned_badge" to listOf("player_id", "position", "badge_id"),
    "statistics_active_match" to listOf("match_id", "ended_revision"),
    "statistics_active_participant" to listOf("match_id", "player_id", "is_ai"),
    "statistics_active_win" to listOf("match_id", "revision", "player_id", "round_serial", "won", "self_drawn", "dealt_in"),
    "statistics_active_item" to listOf("match_id", "revision", "player_id", "item_id", "round_serial", "amount"),
    "statistics_active_win_record" to listOf("match_id", "revision", "player_id", "record"),
    "statistics_player_match_pattern" to listOf("player_id", "match_id", "pattern_id", "win_count"),
    "statistics_player_match_win" to listOf("player_id", "match_id", "size", "hand"),
    "statistics_player_match_item" to listOf("player_id", "match_id", "item_id", "total", "base"),
    "statistics_player_match" to listOf(
        "player_id",
        "match_id",
        "rule_module_id",
        "ended_at_epoch_millis",
        "player_count",
        "human_count",
        "round_count",
        "won_round_count",
        "self_drawn_round_count",
        "dealt_in_round_count",
        "final_rank",
        "final_score",
    ),
)
