package com.doublemoon1119.mahjongcraft.format.persistence.version

/**
 * 一種保存格式從舊版逐步升級到目前版本所需的步驟。每一步只把一個版本轉成下一個版本。
 *
 * 取出步驟之前先檢查整條鏈：版本無效、比目前版本新，或中間缺了一步時直接拒絕，不會留下做到一半的內容。
 *
 * 內容能直接轉換的格式使用 [ConsecutiveMigrations]；步驟需要另外的執行方式時（例如在資料庫交易中暫停等待），以 [stepsFrom]
 * 取出步驟自行依序執行。
 *
 * @param S 一個升級步驟的型別。
 * @property formatName 格式名稱，寫進錯誤訊息，讓讀取失敗時看得出是哪一種資料。
 * @property currentVersion 目前程式寫出與讀取的版本。
 * @property steps 以來源版本為鍵的升級步驟。
 */
open class ConsecutiveSteps<S>(
    val formatName: String,
    val currentVersion: Int,
    private val steps: Map<Int, S> = emptyMap(),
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
     * 先檢查整條鏈，再依執行順序取出從 [version] 到目前版本的每一步。
     *
     * @param version 資料記錄的版本。
     * @return 依序執行的步驟。版本已是目前版本時為空。
     * @throws PersistenceVersionException 見 [preflight]。
     */
    fun stepsFrom(version: Int): List<S> {
        preflight(version)
        return (version until currentVersion).map(steps::getValue)
    }

    /** 每種格式共同的第一個版本。 */
    companion object {
        /** 第一個有效版本。 */
        const val FIRST_VERSION: Int = 1
    }
}
