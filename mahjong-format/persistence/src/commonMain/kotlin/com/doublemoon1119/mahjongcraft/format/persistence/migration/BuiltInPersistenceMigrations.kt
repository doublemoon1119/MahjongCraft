package com.doublemoon1119.mahjongcraft.format.persistence.migration

import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryOutboxEventPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import kotlinx.serialization.json.JsonObject

/**
 * 以來源 schema version 索引的內建存檔 migration。
 *
 * 每個 migration 只負責將該版本轉換到下一個連續版本。
 */
private val builtInPersistenceMigrations: Map<Int, PersistenceMigration> = emptyMap()

/** 以來源版本索引的內建歷史記錄快照升級步驟。 */
private val builtInHistoryRecordingMigrations: Map<Int, (JsonObject) -> JsonObject> = emptyMap()

/** 以來源版本索引的內建單筆歷史事件升級步驟。 */
private val builtInHistoryEventMigrations: Map<Int, (JsonObject) -> JsonObject> = emptyMap()

/** 建立已註冊所有內建存檔 migration 的 registry。 */
fun buildBuiltInPersistenceMigrationRegistry(): PersistenceMigrationRegistry = PersistenceMigrationRegistry(
    migrations = builtInPersistenceMigrations,
)

/** 建立權威狀態中歷史記錄快照（待寫牌譜事件）的內建升級鏈。 */
fun buildBuiltInHistoryRecordingMigrations(): ConsecutiveMigrations<JsonObject> = ConsecutiveMigrations(
    formatName = "history recording",
    currentVersion = HistoryRecordingPersistenceDto.FORMAT_VERSION,
    steps = builtInHistoryRecordingMigrations,
)

/** 建立單獨保存的歷史事件（例如歷史資料庫的待寫事件）的內建升級鏈。 */
fun buildBuiltInHistoryEventMigrations(): ConsecutiveMigrations<JsonObject> = ConsecutiveMigrations(
    formatName = "history event",
    currentVersion = HistoryOutboxEventPersistenceDto.FORMAT_VERSION,
    steps = builtInHistoryEventMigrations,
)
