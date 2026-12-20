package com.doublemoon1119.mahjongcraft.format.persistence.migration

import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceEnvelopeDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceSchema
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.version.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.version.readJsonVersion
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * 權威存檔的升級鏈：依 schema version 逐版升級封套中的權威狀態。
 *
 * [migrations] 的鍵是來源版本，每個 migration 只轉換到下一個版本。
 *
 * @param currentVersion 目前程式支援的 schema version。
 * @param migrations 以來源 schema version 為鍵的 migration。
 */
class PersistenceMigrationRegistry(
    currentVersion: Int = PersistenceSchema.CURRENT_VERSION,
    migrations: Map<Int, PersistenceMigration> = emptyMap(),
) {
    /** 實際執行升級的升級鏈。 */
    private val chain = ConsecutiveMigrations(
        formatName = FORMAT_NAME,
        currentVersion = currentVersion,
        steps = migrations.mapValues { (_, migration) -> migration::migrate },
    )

    /** 目前程式支援的 schema version。 */
    val currentVersion: Int get() = chain.currentVersion

    /**
     * 在解碼封套之前，直接從 JSON 讀出 schema version 並檢查能否升級。
     *
     * 封套格式日後改變時，仍可先讀到版本、拒絕較新的資料。
     *
     * @param document 整份存檔 JSON。
     * @throws PersistenceVersionException 版本欄位不存在或不是整數、版本無效、較新或升級鏈不完整時。
     */
    fun preflight(document: JsonElement) {
        chain.preflight(chain.readJsonVersion(document as? JsonObject ?: JsonObject(emptyMap()), SCHEMA_VERSION_KEY))
    }

    /**
     * 將 [envelope] 逐版轉換成目前版本。
     *
     * @param envelope 待轉換的權威存檔封套。
     * @return 目前版本的封套。
     * @throws PersistenceVersionException 版本無效、較新或升級鏈不完整時。
     */
    fun migrate(envelope: PersistenceEnvelopeDto): PersistenceEnvelopeDto = PersistenceEnvelopeDto(
        schemaVersion = chain.currentVersion,
        state = chain.migrate(envelope.schemaVersion, envelope.state),
    )

    /** 權威存檔封套的固定名稱。 */
    private companion object {
        /** 錯誤訊息中的格式名稱。 */
        const val FORMAT_NAME: String = "authoritative state"

        /** 封套記錄 schema version 的欄位名稱。 */
        const val SCHEMA_VERSION_KEY: String = "schemaVersion"
    }
}
