package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import java.util.concurrent.ConcurrentHashMap

/**
 * 把歷史儲存的記錄交給 SLF4J。
 *
 * 記錄器名稱為 `MahjongCraft/<來源>`，例如 `MahjongCraft/SqliteHistoryStore`，與 MahjongCraft 其他記錄的格式相同，可以用同一組
 * 名稱篩選記錄。
 *
 * SLF4J 不隨這個函式庫帶出，使用這個物件的程式要自己提供。
 */
object Slf4jHistoryLog : HistoryLog {
    /** 各來源的記錄器。 */
    private val loggers = ConcurrentHashMap<String, Logger>()

    override fun isEnabled(source: String, level: HistoryLogLevel): Boolean = logger(source).isEnabledForLevel(level.toSlf4j())

    override fun log(source: String, level: HistoryLogLevel, message: String, cause: Throwable?) {
        // 訊息已經完整，不當成含佔位符的樣式解讀；只有等級、訊息與原因的介面也不會解讀它。
        val logger = logger(source)
        when (level) {
            HistoryLogLevel.TRACE -> logger.trace(message, cause)
            HistoryLogLevel.DEBUG -> logger.debug(message, cause)
            HistoryLogLevel.INFO -> logger.info(message, cause)
            HistoryLogLevel.WARN -> logger.warn(message, cause)
            HistoryLogLevel.ERROR -> logger.error(message, cause)
        }
    }

    /**
     * 取得一個來源的記錄器。
     *
     * @param source 寫出記錄的類別名稱。
     * @return 記錄器。
     */
    private fun logger(source: String): Logger = loggers.getOrPut(source) { LoggerFactory.getLogger("MahjongCraft/$source") }

    /**
     * 轉成 SLF4J 的等級。
     *
     * @return 同名的等級。
     */
    private fun HistoryLogLevel.toSlf4j(): Level = Level.valueOf(name)
}
