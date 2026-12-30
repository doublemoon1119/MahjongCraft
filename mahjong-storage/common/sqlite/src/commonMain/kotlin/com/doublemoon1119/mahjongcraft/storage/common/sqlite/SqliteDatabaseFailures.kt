package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import com.doublemoon1119.mahjongcraft.format.persistence.version.InvalidPersistenceSchemaVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.version.MissingPersistenceMigrationException
import com.doublemoon1119.mahjongcraft.format.persistence.version.PersistenceVersionException
import com.doublemoon1119.mahjongcraft.format.persistence.version.UnsupportedPersistenceSchemaVersionException

/**
 * 一種資料庫無法使用時的錯誤。每個訊息都含資料庫位置、原因，以及玩家可以怎麼處理。
 *
 * @property formatName 資料庫的格式名稱，例如 `sample database`。
 * @property title 開頭大寫的格式名稱。
 */
internal class SqliteDatabaseFailures(private val formatName: String, private val title: String) {
    /**
     * 既有資料庫無法使用，而且換一個版本的 MahjongCraft 也不會改善時的錯誤。
     *
     * @param location 資料庫位置。
     * @param problem 接在位置之後的問題敘述。
     * @param cause 原始例外。沒有時為 null。
     * @return 請玩家移走檔案的錯誤。
     */
    fun unusable(location: String, problem: String, cause: Throwable? = null): IllegalStateException = IllegalStateException(
        "$title $location $problem. The file is left unchanged. Move the file away to start a new $formatName.",
        cause,
    )

    /**
     * 版本表內容無效時的錯誤。
     *
     * @param location 資料庫位置。
     * @param reason 無效的原因。
     * @return 請玩家移走檔案的錯誤。
     */
    fun invalidVersion(location: String, reason: String): IllegalStateException = unusable(location, "has invalid version information: $reason")

    /**
     * 資料庫記錄的版本不能由這個版本的程式讀取或升級時的錯誤。
     *
     * @param location 資料庫位置。
     * @param failure 版本檢查的結果。
     * @return 說明該換用哪種版本的錯誤，原因保留 [failure]。
     */
    fun unsupportedVersion(location: String, failure: PersistenceVersionException): IllegalStateException {
        val message = when (failure) {
            is UnsupportedPersistenceSchemaVersionException ->
                "$title $location was written by a newer MahjongCraft (version ${failure.version}; this MahjongCraft reads up to " +
                    "version ${failure.currentVersion}). The file is left unchanged. Use a newer MahjongCraft, or move the file away " +
                    "to start a new $formatName."
            is MissingPersistenceMigrationException ->
                "$title $location cannot be upgraded by this MahjongCraft (no upgrade from version ${failure.sourceVersion} " +
                    "to ${failure.targetVersion}). The file is left unchanged. Use a MahjongCraft that can upgrade it, or move the " +
                    "file away to start a new $formatName."
            is InvalidPersistenceSchemaVersionException ->
                "$title $location records an invalid version ${failure.version}. The file is left unchanged. Move the file " +
                    "away to start a new $formatName."
            else -> "$title $location cannot be used: ${failure.message}. The file is left unchanged."
        }
        return IllegalStateException(message, failure)
    }

    /**
     * 把開啟資料庫時 SQLite 回報的失敗轉成玩家能處理的錯誤。
     *
     * - 檔案損壞或不是 SQLite 資料庫：同 [unusable]，請玩家移走檔案。
     * - 其他失敗，例如沒有寫入權限、磁碟已滿或檔案被占用：同 [blocked]，檔案本身沒有問題，不請玩家移走。
     *
     * @param location 資料庫位置。
     * @param failure SQLite 回報的失敗。
     * @return 對應的錯誤，原因保留 [failure]。
     */
    fun opening(location: String, failure: SqliteFailureException): IllegalStateException = if (failure.isDamaged) {
        unusable(location, "is damaged or is not a $formatName", failure)
    } else {
        blocked(location, failure.message ?: "SQLite error ${failure.primaryCode}", failure)
    }

    /**
     * 資料庫檔案本身沒有問題，但目前的環境不能使用它時的錯誤。
     *
     * @param location 資料庫位置。
     * @param problem 問題敘述。
     * @param cause 原始例外。沒有時為 null。
     * @return 請玩家檢查權限、空間與占用的錯誤。
     */
    fun blocked(location: String, problem: String, cause: Throwable?): IllegalStateException = IllegalStateException(
        "$title $location could not be opened: $problem. Check that the file and its folder are writable, that the disk has " +
            "free space and that no other program is using the file, then try again.",
        cause,
    )
}
