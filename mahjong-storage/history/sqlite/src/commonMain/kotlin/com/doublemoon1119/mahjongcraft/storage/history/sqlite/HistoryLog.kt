package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/**
 * 接收歷史儲存的記錄。記錄寫到哪裡由使用這個模組的一方決定。
 *
 * 可能同時從多個執行緒呼叫，不得拋出例外。
 */
interface HistoryLog {
    /**
     * 判斷某個來源的這個等級是否需要記錄。用來避免組合不會被記錄的訊息。
     *
     * @param source 寫出記錄的類別名稱，例如 `SqliteHistoryStore`。
     * @param level 等級。
     * @return 需要記錄時為 true。
     */
    fun isEnabled(source: String, level: HistoryLogLevel): Boolean

    /**
     * 寫出一筆記錄。
     *
     * @param source 寫出記錄的類別名稱，例如 `SqliteHistoryStore`。
     * @param level 等級。
     * @param message 完整的訊息。
     * @param cause 造成這筆記錄的失敗。沒有時為 null。
     */
    fun log(source: String, level: HistoryLogLevel, message: String, cause: Throwable? = null)
}
