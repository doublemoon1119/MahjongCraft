package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/**
 * SQLite 執行語句或開啟資料庫時的失敗。
 *
 * @property primaryCode SQLite 的主要結果碼，也就是延伸結果碼的低 8 位；不知道時為 null。
 * @param message SQLite 回報的訊息。
 * @param cause 平台原本的例外。沒有時為 null。
 */
class SqliteFailureException(
    val primaryCode: Int?,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** 資料庫或資料表暫時被其他連線占用。 */
    val isBusy: Boolean
        get() = primaryCode == SQLITE_BUSY || primaryCode == SQLITE_LOCKED

    /** 檔案損壞，或不是 SQLite 資料庫。 */
    val isDamaged: Boolean
        get() = primaryCode == SQLITE_CORRUPT || primaryCode == SQLITE_NOTADB

    /** 從結果碼建立失敗。 */
    companion object {
        /** 資料庫被其他連線占用的結果碼。 */
        private const val SQLITE_BUSY = 5

        /** 資料表被鎖定的結果碼。 */
        private const val SQLITE_LOCKED = 6

        /** 資料庫檔案損壞的結果碼。 */
        private const val SQLITE_CORRUPT = 11

        /** 檔案不是資料庫的結果碼。 */
        private const val SQLITE_NOTADB = 26

        /**
         * 取出延伸結果碼的主要結果碼。
         *
         * @param code 主要或延伸結果碼。
         * @return 主要結果碼。
         */
        fun primaryCodeOf(code: Int): Int = code and 0xFF
    }
}
