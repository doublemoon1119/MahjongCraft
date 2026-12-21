@file:OptIn(ExperimentalWasmJsInterop::class)

package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import kotlin.js.ExperimentalWasmJsInterop

/**
 * 在固定的一條 `node:sqlite` 連線上執行語句，直到 [close] 為止。SQLite 的失敗以 [SqliteFailureException] 回報。
 *
 * @property database 使用的 `DatabaseSync`，由這個 driver 關閉。
 */
internal class NodeConnectionDriver(private val database: JsAny) : SqlDriver {
    /** 是否已經關閉。`DatabaseSync` 重複關閉會失敗，JDBC 不會；兩邊行為相同。 */
    private var closed = false

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> {
        if (parameters == 0 && sql.startsWith("PRAGMA ")) {
            // 準備好的語句只推進一步，incremental_vacuum 因此只回收一頁；exec 執行到結束。
            outcome(execNode(database, sql))
            return QueryResult.Value(0L)
        }
        val changes = outcome(runNodeStatement(database, sql, bind(parameters, binders)))
        return QueryResult.Value(jsToDouble(checkNotNull(changes)).toLong())
    }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> = mapper(NodeCursor(checkNotNull(outcome(queryNodeStatement(database, sql, bind(parameters, binders))))))

    override fun newTransaction(): QueryResult<Transacter.Transaction> = throw UnsupportedOperationException("History transactions are started with explicit statements")

    override fun currentTransaction(): Transacter.Transaction? = null

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) = Unit

    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) = Unit

    override fun notifyListeners(vararg queryKeys: String) = Unit

    override fun close() {
        if (closed) return
        closed = true
        outcome(closeNodeDatabase(database))
    }

    /**
     * 收集語句的參數。
     *
     * @param parameters 參數數量。
     * @param binders 綁定參數的動作。
     * @return 依序排列的 JavaScript 陣列。
     */
    private fun bind(parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?): JsAny {
        val values = newArray(parameters)
        if (binders != null) NodeStatementParameters(values).binders()
        return values
    }
}

/**
 * 把綁定的參數寫進 JavaScript 陣列。沒有綁定的位置為 null。
 *
 * @property values 依序排列的參數。
 */
private class NodeStatementParameters(private val values: JsAny) : SqlPreparedStatement {
    override fun bindBytes(index: Int, bytes: ByteArray?) {
        if (bytes != null) setValue(values, index, bytes.toUint8Array())
    }

    override fun bindLong(index: Int, long: Long?) {
        if (long != null) setLong(values, index, long)
    }

    override fun bindDouble(index: Int, double: Double?) {
        if (double != null) setDouble(values, index, double)
    }

    override fun bindString(index: Int, string: String?) {
        if (string == null) return
        // node:sqlite 讀回文字時停在第一個 NUL，因此不寫入讀不回來的內容。歷史資料的 JSON 與識別碼都不含這個字元。
        require('\u0000' !in string) { "node:sqlite cannot read back text that contains a NUL character" }
        setString(values, index, string)
    }

    override fun bindBoolean(index: Int, boolean: Boolean?) = bindLong(index, boolean?.let { if (it) 1L else 0L })
}

/**
 * 已經讀完的查詢結果。內容的型別和要求的不同時，以 SQLite 的規則轉換，與 JDBC 相同。
 *
 * @property rows 每列一個陣列的 JavaScript 陣列。
 */
private class NodeCursor(private val rows: JsAny) : SqlCursor {
    /** 目前所在的列；開始之前為 -1。 */
    private var row = -1

    override fun next(): QueryResult.Value<Boolean> = QueryResult.Value(++row < arrayLength(rows))

    override fun getString(index: Int): String? = cellText(rows, row, index)

    override fun getLong(index: Int): Long? = if (isNullCell(rows, row, index)) null else cellLong(rows, row, index)

    override fun getBytes(index: Int): ByteArray? = cellBytes(rows, row, index)?.uint8ArrayToByteArray()

    override fun getDouble(index: Int): Double? = if (isNullCell(rows, row, index)) null else cellDouble(rows, row, index)

    override fun getBoolean(index: Int): Boolean? = getLong(index)?.let { it != 0L }
}

/**
 * 建立全為 null 的陣列。
 *
 * @param size 長度。
 * @return 陣列。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun newArray(size: Int): JsAny = js("new Array(size).fill(null)")

/**
 * 寫入一個物件。
 *
 * @param array 陣列。
 * @param index 索引。
 * @param value 物件。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun setValue(array: JsAny, index: Int, value: JsAny): Unit = js("{ array[index] = value; }")

/**
 * 以 `BigInt` 寫入一個整數。
 *
 * @param array 陣列。
 * @param index 索引。
 * @param value 整數。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun setLong(array: JsAny, index: Int, value: Long): Unit = js("{ array[index] = value; }")

/**
 * 寫入一個浮點數。
 *
 * @param array 陣列。
 * @param index 索引。
 * @param value 浮點數。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun setDouble(array: JsAny, index: Int, value: Double): Unit = js("{ array[index] = value; }")

/**
 * 寫入一段文字。
 *
 * @param array 陣列。
 * @param index 索引。
 * @param value 文字。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun setString(array: JsAny, index: Int, value: String): Unit = js("{ array[index] = value; }")

/**
 * 把 JavaScript 數值轉成浮點數。
 *
 * @param value 數值。
 * @return 浮點數。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun jsToDouble(value: JsAny): Double = js("value")

/**
 * 讀取陣列長度。
 *
 * @param array 陣列。
 * @return 長度。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun arrayLength(array: JsAny): Int = js("array.length")

/**
 * 判斷一格是否為 NULL。
 *
 * @param rows 全部的列。
 * @param row 列。
 * @param column 欄。
 * @return 是 NULL 時為 true。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun isNullCell(rows: JsAny, row: Int, column: Int): Boolean = js("rows[row][column] === null")

/**
 * 以位元組讀取一格。文字以 UTF-8 表示。
 *
 * @param rows 全部的列。
 * @param row 列。
 * @param column 欄。
 * @return `Uint8Array`；NULL 為 null。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun cellBytes(rows: JsAny, row: Int, column: Int): JsAny? = js(
    """{
        const value = rows[row][column];
        return value === null || value instanceof Uint8Array ? value : new TextEncoder().encode(String(value));
    }""",
)

/**
 * 以文字讀取一格。
 *
 * @param rows 全部的列。
 * @param row 列。
 * @param column 欄。
 * @return 文字；NULL 為 null。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun cellText(rows: JsAny, row: Int, column: Int): String? = js("rows[row][column] === null ? null : String(rows[row][column])")

/**
 * 以整數讀取一格。小數取整數部分，文字取開頭的整數，超過 64 位元範圍時取最接近的值。
 *
 * @param rows 全部的列。
 * @param row 列。
 * @param column 欄。
 * @return 整數。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun cellLong(rows: JsAny, row: Int, column: Int): Long = js(
    """{
        const value = rows[row][column];
        if (typeof value === 'bigint') return value;
        const maximum = 2n ** 63n - 1n;
        const minimum = -(2n ** 63n);
        let integer = 0n;
        if (typeof value === 'number') {
            integer = value >= 2 ** 63 ? maximum : value <= -(2 ** 63) ? minimum : BigInt(Math.trunc(value));
        } else if (typeof value === 'string') {
            integer = BigInt(/^\s*([+-]?\d+)/.exec(value)?.[1].replace('+', '') ?? 0);
        }
        return integer > maximum ? maximum : integer < minimum ? minimum : integer;
    }""",
)

/**
 * 以浮點數讀取一格。
 *
 * @param rows 全部的列。
 * @param row 列。
 * @param column 欄。
 * @return 浮點數。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun cellDouble(rows: JsAny, row: Int, column: Int): Double = js("Number(rows[row][column])")
