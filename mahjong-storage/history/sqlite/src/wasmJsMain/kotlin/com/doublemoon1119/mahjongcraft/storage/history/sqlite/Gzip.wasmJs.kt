@file:OptIn(ExperimentalWasmJsInterop::class)

package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlin.js.ExperimentalWasmJsInterop

// wasmJs 只在 Node 上執行，所以使用 Node 內建 zlib 的同步 API；輸出上限交給 zlib 的 maxOutputLength。
internal actual fun gzip(bytes: ByteArray): ByteArray = toByteArray(nodeGzip(toUint8Array(bytes)))

internal actual fun gunzip(stored: ByteArray, maximumBytes: Int): GunzipResult {
    val outcome = nodeGunzip(toUint8Array(stored), maximumBytes)
    val failureCode = failureCode(outcome) ?: return GunzipResult.Restored(toByteArray(restoredBytes(outcome)))
    return if (failureCode == "ERR_BUFFER_TOO_LARGE") {
        GunzipResult.TooLarge
    } else {
        GunzipResult.Unreadable(IllegalStateException("gzip data cannot be restored: ${failureMessage(outcome)}"))
    }
}

/**
 * 把位元組複製成 `Uint8Array`。
 *
 * @param bytes 位元組。
 * @return 內容相同的 `Uint8Array`。
 */
private fun toUint8Array(bytes: ByteArray): JsAny {
    val array = newUint8Array(bytes.size)
    bytes.forEachIndexed { index, byte -> setByte(array, index, byte.toInt() and 0xFF) }
    return array
}

/**
 * 把 `Uint8Array` 複製成位元組。
 *
 * @param array `Uint8Array`。
 * @return 內容相同的位元組。
 */
private fun toByteArray(array: JsAny): ByteArray = ByteArray(lengthOf(array)) { index -> byteAt(array, index).toByte() }

/**
 * 以 Node 的 `zlib.gzipSync` 壓縮。
 *
 * @param input `Uint8Array`。
 * @return 壓縮後的 `Buffer`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun nodeGzip(input: JsAny): JsAny = js("globalThis.process.getBuiltinModule('node:zlib').gzipSync(input)")

/**
 * 以 Node 的 `zlib.gunzipSync` 在輸出上限內解壓，把例外轉成物件。
 *
 * @param input `Uint8Array`。
 * @param limit 輸出位元組上限。
 * @return 成功時為 `{ bytes }`；失敗時為 `{ code, message }`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun nodeGunzip(input: JsAny, limit: Int): JsAny = js(
    """(() => {
        try {
            return { bytes: globalThis.process.getBuiltinModule('node:zlib').gunzipSync(input, { maxOutputLength: limit }) };
        } catch (error) {
            return { code: String(error.code ?? ''), message: String(error.message) };
        }
    })()""",
)

/**
 * 讀取 [nodeGunzip] 失敗時的錯誤代碼。
 *
 * @param outcome [nodeGunzip] 的結果。
 * @return 錯誤代碼；成功時為 null。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun failureCode(outcome: JsAny): String? = js("outcome.code ?? null")

/**
 * 讀取 [nodeGunzip] 失敗時的錯誤訊息。
 *
 * @param outcome [nodeGunzip] 的結果。
 * @return 錯誤訊息。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun failureMessage(outcome: JsAny): String = js("outcome.message")

/**
 * 讀取 [nodeGunzip] 成功時的輸出。
 *
 * @param outcome [nodeGunzip] 的結果。
 * @return 解壓後的 `Buffer`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun restoredBytes(outcome: JsAny): JsAny = js("outcome.bytes")

/**
 * 建立指定長度的 `Uint8Array`。
 *
 * @param size 長度。
 * @return 全為 0 的 `Uint8Array`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun newUint8Array(size: Int): JsAny = js("new Uint8Array(size)")

/**
 * 寫入 `Uint8Array` 的一個元素。
 *
 * @param array `Uint8Array`。
 * @param index 索引。
 * @param value 0 到 255 的值。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun setByte(array: JsAny, index: Int, value: Int): Unit = js("{ array[index] = value; }")

/**
 * 讀取 `Uint8Array` 的一個元素。
 *
 * @param array `Uint8Array`。
 * @param index 索引。
 * @return 0 到 255 的值。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun byteAt(array: JsAny, index: Int): Int = js("array[index]")

/**
 * 讀取 `Uint8Array` 的長度。
 *
 * @param array `Uint8Array`。
 * @return 元素數。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun lengthOf(array: JsAny): Int = js("array.length")
