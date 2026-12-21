package com.doublemoon1119.mahjongcraft.format.persistence.version

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * 一種保存格式從舊版逐步升級到目前版本的升級鏈，每一步把內容轉成下一個版本的內容。
 *
 * @param T 升級時處理的內容型別，例如 JSON 物件或 NBT。
 * @param formatName 格式名稱，見 [ConsecutiveSteps.formatName]。
 * @param currentVersion 目前程式寫出與讀取的版本。
 * @param steps 以來源版本為鍵的升級步驟，每一步回傳下一個版本的內容。
 */
class ConsecutiveMigrations<T>(
    formatName: String,
    currentVersion: Int,
    steps: Map<Int, (T) -> T> = emptyMap(),
) : ConsecutiveSteps<(T) -> T>(formatName, currentVersion, steps) {
    /**
     * 先檢查整條鏈，再依序執行從 [version] 到目前版本的每一步。
     *
     * @param version 資料記錄的版本。
     * @param value 該版本的內容。
     * @return 目前版本的內容。版本已是目前版本時原樣回傳。
     * @throws PersistenceVersionException 見 [preflight]。
     */
    fun migrate(version: Int, value: T): T = stepsFrom(version).fold(value) { current, step -> step(current) }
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
