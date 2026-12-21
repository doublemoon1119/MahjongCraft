package com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0

import kotlinx.serialization.json.JsonObject

/**
 * 一種擴充保存資料的格式版本與升級步驟。保存資料會記錄寫入時的版本，讀取時依序執行升級步驟，把舊版內容轉成目前版本後才解碼。
 *
 * 每一步只把一個版本轉成下一個版本，處理的是解碼前的 JSON 物件。例如第 2 版把欄位 `count` 改名成 `tileCount`：
 *
 * ```
 * PersistenceDtoVersioning.of(currentVersion = 2) {
 *     step(fromVersion = 1) { payload -> JsonObject(payload - "count" + ("tileCount" to payload.getValue("count"))) }
 * }
 * ```
 *
 * 登記時會檢查從第 1 版到目前版本的每一步都存在。
 *
 * @property currentVersion 目前寫出的版本。
 * @property steps 以來源版本為鍵的升級步驟。
 */
class PersistenceDtoVersioning private constructor(
    val currentVersion: Int,
    private val steps: Map<Int, (JsonObject) -> JsonObject>,
) {
    /**
     * 取得以來源版本為鍵的升級步驟複本。
     *
     * @return 升級步驟的獨立複本。
     */
    internal fun steps(): Map<Int, (JsonObject) -> JsonObject> = steps.toMap()

    /**
     * 逐步加入升級步驟。
     *
     * @property currentVersion 目前寫出的版本。
     */
    class Builder internal constructor(private val currentVersion: Int) {
        /** 已加入的升級步驟。 */
        private val steps = linkedMapOf<Int, (JsonObject) -> JsonObject>()

        /**
         * 加入把 [fromVersion] 轉成下一個版本的一步。
         *
         * @param fromVersion 這一步的來源版本。
         * @param transform 把來源版本的 JSON 物件轉成下一個版本的函式。
         * @throws IllegalArgumentException 同一個來源版本已有一步時。
         */
        fun step(fromVersion: Int, transform: (JsonObject) -> JsonObject) {
            require(fromVersion !in steps) { "Duplicate persistence step from version $fromVersion" }
            steps[fromVersion] = transform
        }

        /**
         * 建立不可變的版本設定。
         *
         * @return 含目前版本與升級步驟的設定。
         */
        internal fun build(): PersistenceDtoVersioning = PersistenceDtoVersioning(currentVersion, steps.toMap())
    }

    /** 建立版本設定的入口。 */
    companion object {
        /** 第 1 版、沒有升級步驟。所有保存資料的預設。 */
        val INITIAL: PersistenceDtoVersioning = PersistenceDtoVersioning(TypedPersistenceDto.FIRST_TYPE_VERSION, emptyMap())

        /**
         * 建立目前版本為 [currentVersion] 的版本設定。
         *
         * @param currentVersion 目前寫出的版本。
         * @param steps 加入升級步驟的設定區塊。
         * @return 版本設定。
         */
        fun of(currentVersion: Int, steps: Builder.() -> Unit): PersistenceDtoVersioning = Builder(currentVersion).apply(steps).build()
    }
}
