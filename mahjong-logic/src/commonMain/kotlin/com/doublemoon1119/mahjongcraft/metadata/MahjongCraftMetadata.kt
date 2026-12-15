package com.doublemoon1119.mahjongcraft.metadata

import com.doublemoon1119.mahjongcraft.logic.base.NamespacedId

/**
 * MahjongCraft 跨平台共用的專案識別資訊。
 *
 * - 實際值由 root Gradle project metadata 單一來源產生。MahjongCraft 自己的模組與內建規則應引用此物件，
 *   不應自行寫入 MahjongCraft 的 namespace。
 * - 這個 namespace 只屬於 MahjongCraft。第三方擴充用自己的 namespace 建立 ID，不使用 [id]。
 */
object MahjongCraftMetadata {
    /** MahjongCraft 的穩定專案 ID，同時作為內建資料的 namespace。 */
    const val PROJECT_ID: String = GeneratedMahjongCraftMetadata.PROJECT_ID

    /** 玩家可見的專案名稱。 */
    const val PROJECT_DISPLAY_NAME: String = GeneratedMahjongCraftMetadata.PROJECT_DISPLAY_NAME

    /**
     * 將相對路徑組成 MahjongCraft 內建的完整 namespaced ID。
     *
     * @param path 不含 namespace 與冒號的相對識別路徑。
     * @return 使用 [PROJECT_ID] 作為 namespace 的完整識別碼。
     * @throws IllegalArgumentException 若 [path] 為空、已包含 namespace，或組出的 ID 不符合 [NamespacedId] 格式。
     */
    fun id(path: String): String {
        require(path.isNotBlank()) { "ID path must not be blank." }
        require(':' !in path) { "ID path must not contain a namespace: $path" }
        val id = "$PROJECT_ID:$path"
        NamespacedId.requireValid(id) { "ID path contains characters outside the namespaced ID format: $path" }
        return id
    }
}
