@file:OptIn(ExperimentalWasmJsInterop::class)

package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import kotlin.js.ExperimentalWasmJsInterop

/**
 * 把儲存模組的記錄寫到 `console`。訊息以 `[MahjongCraft/<來源>]` 開頭，原因附在後面。
 *
 * @property minimumLevel 要寫出的最低等級。
 */
class ConsoleStorageLog(private val minimumLevel: StorageLogLevel = StorageLogLevel.INFO) : StorageLog {
    override fun isEnabled(source: String, level: StorageLogLevel): Boolean = level >= minimumLevel

    override fun log(source: String, level: StorageLogLevel, message: String, cause: Throwable?) {
        if (!isEnabled(source, level)) return
        val text = "[MahjongCraft/$source] $message" + cause?.let { "\n${it.stackTraceToString()}" }.orEmpty()
        when (level) {
            StorageLogLevel.TRACE, StorageLogLevel.DEBUG -> consoleDebug(text)
            StorageLogLevel.INFO -> consoleInfo(text)
            StorageLogLevel.WARN -> consoleWarn(text)
            StorageLogLevel.ERROR -> consoleError(text)
        }
    }
}

/**
 * 以 `console.debug` 寫出訊息。
 *
 * @param text 訊息。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun consoleDebug(text: String): Unit = js("console.debug(text)")

/**
 * 以 `console.info` 寫出訊息。
 *
 * @param text 訊息。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun consoleInfo(text: String): Unit = js("console.info(text)")

/**
 * 以 `console.warn` 寫出訊息。
 *
 * @param text 訊息。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun consoleWarn(text: String): Unit = js("console.warn(text)")

/**
 * 以 `console.error` 寫出訊息。
 *
 * @param text 訊息。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun consoleError(text: String): Unit = js("console.error(text)")
