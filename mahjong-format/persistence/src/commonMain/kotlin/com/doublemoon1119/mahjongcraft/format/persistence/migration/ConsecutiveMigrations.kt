package com.doublemoon1119.mahjongcraft.format.persistence.migration

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * 一種保存格式從舊版逐步升級到目前版本的升級鏈。每一步只把一個版本轉成下一個版本。
 *
 * 執行任何一步之前先檢查整條鏈：版本無效、比目前版本新，或中間缺了一步時直接拒絕，不會留下做到一半的內容。
 *
 * @param T 升級時處理的內容型別，例如 JSON 物件或 NBT。
 * @property formatName 格式名稱，寫進錯誤訊息，讓讀取失敗時看得出是哪一種資料。
 * @property currentVersion 目前程式寫出與讀取的版本。
 * @property steps 以來源版本為鍵的升級步驟，每一步回傳下一個版本的內容。
 */
class ConsecutiveMigrations<T>(
    val formatName: String,
    val currentVersion: Int,
    private val steps: Map<Int, (T) -> T> = emptyMap(),
) {
    init {
        require(currentVersion >= FIRST_VERSION) { "Current version of $formatName must be positive" }
        require(steps.keys.all { it in FIRST_VERSION until currentVersion }) {
            "Migration source versions of $formatName must be positive and older than the current version"
        }
    }

    /**
     * 檢查 [version] 的資料能否升級到目前版本，不執行任何一步。
     *
     * @param version 資料記錄的版本。
     * @throws InvalidPersistenceSchemaVersionException 版本小於第一版時。
     * @throws UnsupportedPersistenceSchemaVersionException 版本比目前版本新時。
     * @throws MissingPersistenceMigrationException 中間缺少任何一步時。
     */
    fun preflight(version: Int) {
        if (version < FIRST_VERSION) throw InvalidPersistenceSchemaVersionException(formatName, version)
        if (version > currentVersion) throw UnsupportedPersistenceSchemaVersionException(formatName, version, currentVersion)
        (version until currentVersion).firstOrNull { it !in steps }?.let { missing ->
            throw MissingPersistenceMigrationException(formatName, missing, missing + 1)
        }
    }

    /**
     * 先檢查整條鏈，再依序執行從 [version] 到目前版本的每一步。
     *
     * @param version 資料記錄的版本。
     * @param value 該版本的內容。
     * @return 目前版本的內容。版本已是目前版本時原樣回傳。
     * @throws PersistenceVersionException 見 [preflight]。
     */
    fun migrate(version: Int, value: T): T {
        preflight(version)
        return (version until currentVersion).fold(value) { current, source -> steps.getValue(source)(current) }
    }

    /** 每種格式共同的第一個版本。 */
    companion object {
        /** 第一個有效版本。 */
        const val FIRST_VERSION: Int = 1
    }
}

/**
 * 從 JSON 物件讀出記錄版本的欄位。欄位必須是不加引號的整數。
 *
 * @param document 保存資料的 JSON 物件。
 * @param versionKey 記錄版本的欄位名稱。
 * @return 資料記錄的版本。
 * @throws MalformedPersistenceSchemaVersionException 欄位不存在，或不是不加引號的整數時。
 */
fun ConsecutiveMigrations<*>.readJsonVersion(document: JsonObject, versionKey: String): Int {
    val field = document[versionKey]
    return (field as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
        ?: throw MalformedPersistenceSchemaVersionException(formatName, versionKey, field?.toString())
}

/**
 * 升級一份在 [versionKey] 記錄自身版本的 JSON 物件，升級後把版本欄位改成目前版本。
 *
 * @param document 要升級的 JSON 物件。
 * @param versionKey 記錄版本的欄位名稱。
 * @return 目前版本的 JSON 物件。版本已是目前版本時原樣回傳。
 * @throws PersistenceVersionException 版本欄位不存在或不是整數，以及 [ConsecutiveMigrations.preflight] 列出的情況。
 */
fun ConsecutiveMigrations<JsonObject>.migrateJson(document: JsonObject, versionKey: String): JsonObject {
    val version = readJsonVersion(document, versionKey)
    if (version == currentVersion) return document
    val migrated = migrate(version, document)
    return JsonObject(migrated + (versionKey to JsonPrimitive(currentVersion)))
}
