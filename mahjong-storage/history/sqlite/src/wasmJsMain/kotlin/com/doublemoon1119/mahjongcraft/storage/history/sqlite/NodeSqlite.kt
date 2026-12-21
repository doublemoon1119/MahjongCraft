@file:OptIn(ExperimentalWasmJsInterop::class)

package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlin.js.ExperimentalWasmJsInterop

// `node:sqlite` 的最小包裝。JavaScript 的例外不能可靠地在 Kotlin 端讀出結果碼，因此每個可能失敗的呼叫都在 JavaScript 端
// 接住例外，回傳 `{ value }` 或 `{ error }`，由 [outcome] 轉成 [SqliteFailureException]。

/** 可以使用的最低 Node 版本，寫進錯誤訊息。 */
internal const val MINIMUM_NODE_VERSION: String = "22.16.0"

/**
 * 判斷 Node 版本是否有歷史資料庫需要的 `node:sqlite` 功能。23 版沒有以陣列傳回列的功能。
 *
 * @param version Node 版本，例如 `22.16.0`。
 * @return 可以使用時為 true。
 */
internal fun isSupportedNodeVersion(version: String): Boolean {
    val parts = version.split('.')
    val major = parts.getOrNull(0)?.toIntOrNull() ?: return false
    val minor = parts.getOrNull(1)?.toIntOrNull() ?: return false
    return major >= 24 || (major == 22 && minor >= 16)
}

/**
 * 取得執行環境的 Node 版本。
 *
 * @return 版本；不是在 Node 執行時為 null。
 */
internal fun nodeVersion(): String? = js("globalThis.process?.versions?.node ?? null")

/**
 * 正規化成絕對路徑。
 *
 * @param path 檔案路徑。
 * @return 絕對路徑。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
internal fun resolveNodePath(path: String): String = js("globalThis.process.getBuiltinModule('node:path').resolve(path)")

/**
 * 開啟一條連線。
 *
 * 只開啟既有檔案時以 `mode=rw` 的檔案網址表示，路徑中的特殊字元由 Node 處理。
 *
 * @param path 資料庫的絕對路徑。
 * @param createIfMissing 檔案不存在時是否建立。
 * @param timeoutMillis 資料庫被鎖住時最多等待的毫秒數。
 * @return `DatabaseSync` 的 `{ value }` 或 `{ error }`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
internal fun openNodeDatabase(path: String, createIfMissing: Boolean, timeoutMillis: Int): JsAny = js(
    """{
        try {
            const url = globalThis.process.getBuiltinModule('node:url').pathToFileURL(path);
            url.searchParams.set('mode', createIfMissing ? 'rwc' : 'rw');
            const sqlite = globalThis.process.getBuiltinModule('node:sqlite');
            return { value: new sqlite.DatabaseSync(url, { enableForeignKeyConstraints: false, timeout: timeoutMillis }) };
        } catch (error) {
            return { error };
        }
    }""",
)

/**
 * 關閉連線。
 *
 * @param database `DatabaseSync`。
 * @return `{ value }` 或 `{ error }`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
internal fun closeNodeDatabase(database: JsAny): JsAny = js("{ try { database.close(); return { value: null }; } catch (error) { return { error }; } }")

/**
 * 把一段沒有參數的語句執行到結束。
 *
 * @param database `DatabaseSync`。
 * @param sql 語句。
 * @return `{ value }` 或 `{ error }`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
internal fun execNode(database: JsAny, sql: String): JsAny = js("{ try { database.exec(sql); return { value: null }; } catch (error) { return { error }; } }")

/**
 * 執行一段會寫入的語句。
 *
 * @param database `DatabaseSync`。
 * @param sql 語句。
 * @param parameters 依序綁定的參數陣列。
 * @return 改變的列數，格式為 `{ value }` 或 `{ error }`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
internal fun runNodeStatement(database: JsAny, sql: String, parameters: JsAny): JsAny = js(
    """{
        try {
            return { value: Number(database.prepare(sql).run(...parameters).changes) };
        } catch (error) {
            return { error };
        }
    }""",
)

/**
 * 執行一段查詢並讀完所有列。整數以 `BigInt` 傳回，不會失去精確度。
 *
 * @param database `DatabaseSync`。
 * @param sql 語句。
 * @param parameters 依序綁定的參數陣列。
 * @return 每列一個陣列，格式為 `{ value }` 或 `{ error }`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
internal fun queryNodeStatement(database: JsAny, sql: String, parameters: JsAny): JsAny = js(
    """{
        try {
            const statement = database.prepare(sql);
            statement.setReadBigInts(true);
            statement.setReturnArrays(true);
            return { value: statement.all(...parameters) };
        } catch (error) {
            return { error };
        }
    }""",
)

/**
 * 取出呼叫結果，失敗時轉成 [SqliteFailureException]。
 *
 * @param outcome 上面各個呼叫傳回的 `{ value }` 或 `{ error }`。
 * @return 成功時的值。
 */
internal fun outcome(outcome: JsAny): JsAny? {
    val message = errorMessage(outcome) ?: return outcomeValue(outcome)
    throw SqliteFailureException(
        primaryCode = errorCode(outcome).takeIf { it > 0 }?.let(SqliteFailureException::primaryCodeOf),
        message = message,
    )
}

/**
 * 讀取失敗訊息。
 *
 * @param outcome 呼叫結果。
 * @return 訊息；成功時為 null。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun errorMessage(outcome: JsAny): String? = js("('error' in outcome) ? String(outcome.error?.message ?? outcome.error) : null")

/**
 * 讀取 SQLite 結果碼。
 *
 * @param outcome 呼叫結果。
 * @return 結果碼；失敗不是來自 SQLite 時為 0。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun errorCode(outcome: JsAny): Int = js("Number(outcome.error?.errcode ?? 0)")

/**
 * 讀取成功的值。
 *
 * @param outcome 呼叫結果。
 * @return 值。沒有內容的呼叫為 null。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun outcomeValue(outcome: JsAny): JsAny? = js("outcome.value")
