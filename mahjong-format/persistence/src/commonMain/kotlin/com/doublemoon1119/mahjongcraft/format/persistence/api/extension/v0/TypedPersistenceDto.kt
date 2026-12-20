package com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0

import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceDtoRegistry
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * 以穩定 type key 包裝可由第三方擴充、並由 [PersistenceDtoRegistry] 轉換的 persistence DTO payload。
 *
 * @property typeKey 由規則模組註冊、跨存檔版本維持穩定的型別識別字串。
 * @property payload 對應具體 persistence DTO 的完整 JSON object。
 * @property typeVersion 寫入 [payload] 時這個 type key 的格式版本，見 [PersistenceDtoVersioning]。
 * 第 1 版不寫出，讀到沒有這個欄位的資料就是第 1 版。
 */
@Serializable
@SerialName("typed")
data class TypedPersistenceDto(
    val typeKey: String,
    val payload: JsonObject,
    val typeVersion: Int = FIRST_TYPE_VERSION,
) {
    /** 第一個格式版本。 */
    companion object {
        /** 每個 type key 的第一個格式版本。 */
        const val FIRST_TYPE_VERSION: Int = 1
    }
}
