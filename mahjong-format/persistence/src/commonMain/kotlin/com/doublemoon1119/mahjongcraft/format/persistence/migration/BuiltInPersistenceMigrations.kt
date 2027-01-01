package com.doublemoon1119.mahjongcraft.format.persistence.migration

import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryOutboxEventPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.renaming.withCurrentPersistenceIds
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * 以來源 schema version 索引的內建存檔 migration。
 *
 * 每個 migration 只負責將該版本轉換到下一個連續版本。
 */
private val builtInPersistenceMigrations: Map<Int, PersistenceMigration> = mapOf(1 to PersistenceMigration(::withCurrentStateIds))

/** 以來源版本索引的內建歷史記錄快照升級步驟。 */
private val builtInHistoryRecordingMigrations: Map<Int, (JsonObject) -> JsonObject> = mapOf(1 to ::withCurrentRecordingIds)

/** 以來源版本索引的內建單筆歷史事件升級步驟。 */
private val builtInHistoryEventMigrations: Map<Int, (JsonObject) -> JsonObject> = mapOf(1 to ::withCurrentEventIds)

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

/**
 * 更換權威狀態中已更名的牌種與牌河。歷史記錄快照有自己的版本，留給它的升級鏈處理。
 *
 * @param state 第 1 版的權威狀態。
 * @return 使用目前識別碼的權威狀態。
 */
private fun withCurrentStateIds(state: JsonObject): JsonObject = JsonObject(state.mapValues { (key, value) -> if (key == HISTORY_RECORDING_KEY) value else value.withCurrentPersistenceIds() })

/**
 * 更換歷史記錄快照中已更名的牌種與牌河。待寫事件與轉移中最近接收的批次都逐筆套用單筆事件的改寫，重送時才能認出同一筆事件。
 *
 * @param recording 第 1 版的歷史記錄快照。
 * @return 使用目前識別碼的歷史記錄快照。
 */
private fun withCurrentRecordingIds(recording: JsonObject): JsonObject = recording
    .withField("pendingEvents", ::withCurrentEventListIds)
    .withField("transfersByMatchId") { transfers ->
        if (transfers !is JsonObject) return@withField transfers
        JsonObject(transfers.mapValues { (_, transfer) -> (transfer as? JsonObject)?.withField("lastAcceptedBatch", ::withCurrentEventListIds) ?: transfer })
    }

/**
 * 對一串歷史事件逐筆套用 [withCurrentEventIds]。不是陣列時原樣回傳，由之後的解碼回報格式錯誤。
 *
 * @param events 保存的事件陣列。
 * @return 使用目前識別碼的事件陣列。
 */
private fun withCurrentEventListIds(events: JsonElement): JsonElement = (events as? JsonArray)?.let { list -> JsonArray(list.map { (it as? JsonObject)?.let(::withCurrentEventIds) ?: it }) } ?: events

/**
 * 更換一筆歷史事件中已更名的牌種與牌河。
 *
 * @param event 第 1 版的歷史事件。
 * @return 使用目前識別碼的歷史事件。
 */
private fun withCurrentEventIds(event: JsonObject): JsonObject = JsonObject(event.mapValues { (_, value) -> value.withCurrentPersistenceIds() })

/**
 * 改寫物件的一個欄位。
 *
 * @receiver 要改寫的物件。
 * @param key 欄位名稱。
 * @param rewrite 改寫欄位的值。
 * @return 改寫後的物件；沒有這個欄位時為原物件。
 */
private fun JsonObject.withField(key: String, rewrite: (JsonElement) -> JsonElement): JsonObject = this[key]?.let { JsonObject(this + (key to rewrite(it))) } ?: this

/** 歷史記錄快照在權威狀態中的欄位名稱。 */
private const val HISTORY_RECORDING_KEY: String = "historyRecordingState"
