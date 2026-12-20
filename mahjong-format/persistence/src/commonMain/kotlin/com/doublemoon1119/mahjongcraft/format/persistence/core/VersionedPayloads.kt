package com.doublemoon1119.mahjongcraft.format.persistence.core

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoVersioning
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.migration.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.format.persistence.migration.PersistenceVersionException
import kotlinx.serialization.json.JsonObject

/**
 * 一個 type key 的版本與升級鏈。登記時建立，複製並檢查升級步驟。
 *
 * @param typeKey 保存資料的 type key，寫進錯誤訊息。
 * @param versioning 登記時提供的版本設定。
 * @throws PersistenceVersionException 從第 1 版到目前版本缺少任何一步時。
 */
internal class VersionedPayloads(typeKey: String, versioning: PersistenceDtoVersioning) {
    /** 升級鏈。 */
    private val chain = ConsecutiveMigrations(
        formatName = "persistence type $typeKey",
        currentVersion = versioning.currentVersion,
        steps = versioning.steps(),
    ).also { it.preflight(TypedPersistenceDto.FIRST_TYPE_VERSION) }

    /** 寫出時記錄的版本。 */
    val currentVersion: Int get() = chain.currentVersion

    /**
     * 把保存資料的內容升級到目前版本。
     *
     * @param dto 保存資料。
     * @return 目前版本的內容。
     * @throws PersistenceVersionException 版本無效或比目前版本新時。
     */
    fun currentPayload(dto: TypedPersistenceDto): JsonObject = chain.migrate(dto.typeVersion, dto.payload)
}
