package com.doublemoon1119.mahjongcraft.storage.common.sqlite

/**
 * 以固定來源寫出記錄。
 *
 * @property log 接收記錄的一方。
 * @property source 寫出記錄的類別名稱。
 */
class StorageLogger(private val log: StorageLog, private val source: String) {
    /**
     * 記錄開發時使用的細節。
     *
     * @param message 完整的訊息。
     */
    fun debug(message: String) = log.log(source, StorageLogLevel.DEBUG, message)

    /**
     * 記錄一般運作的事件。
     *
     * @param message 完整的訊息。
     */
    fun info(message: String) = log.log(source, StorageLogLevel.INFO, message)

    /**
     * 記錄警告。
     *
     * @param message 完整的訊息。
     * @param cause 造成警告的失敗。沒有時為 null。
     */
    fun warn(message: String, cause: Throwable? = null) = log.log(source, StorageLogLevel.WARN, message, cause)

    /**
     * 記錄錯誤。
     *
     * @param message 完整的訊息。
     * @param cause 造成錯誤的失敗。沒有時為 null。
     */
    fun error(message: String, cause: Throwable? = null) = log.log(source, StorageLogLevel.ERROR, message, cause)
}
