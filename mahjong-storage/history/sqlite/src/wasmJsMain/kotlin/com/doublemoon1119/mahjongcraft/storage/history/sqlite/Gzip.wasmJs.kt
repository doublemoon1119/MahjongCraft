@file:OptIn(ExperimentalWasmJsInterop::class)

package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.toUint8Array
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.uint8ArrayLength
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.uint8ArrayToByteArray
import kotlinx.coroutines.await
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.Promise

// 使用瀏覽器與 Node 共有的壓縮串流。串流只有非同步的介面，因此逐塊等待並在 Kotlin 端累計大小。

internal actual suspend fun gzip(bytes: ByteArray): ByteArray = when (val result = readAll(gzipReader(bytes.toUint8Array()), Int.MAX_VALUE)) {
    is GunzipResult.Restored -> result.bytes
    is GunzipResult.Unreadable -> throw result.cause
    GunzipResult.TooLarge -> error("Compressed data exceeds the largest possible array")
}

internal actual suspend fun inflateGzip(stored: ByteArray, maximumBytes: Int): GunzipResult = readAll(gunzipReader(stored.toUint8Array()), maximumBytes)

/**
 * 逐塊讀完一個串流。超過上限、讀取失敗或被取消時取消串流，不再處理剩下的內容。
 *
 * @param reader 串流的 `ReadableStreamDefaultReader`。
 * @param maximumBytes 輸出位元組上限。
 * @return 全部輸出、超過上限，或串流回報的失敗。
 */
internal suspend fun readAll(reader: JsAny, maximumBytes: Int): GunzipResult {
    val chunks = mutableListOf<ByteArray>()
    var size = 0L
    var finished = false
    try {
        while (true) {
            val step: JsAny = readChunk(reader).await()
            val failure = failureMessage(step)
            if (failure != null) return GunzipResult.Unreadable(IllegalStateException("gzip data cannot be processed: $failure"))
            val chunk = chunkBytes(step) ?: break
            size += uint8ArrayLength(chunk)
            if (size > maximumBytes) return GunzipResult.TooLarge
            chunks += chunk.uint8ArrayToByteArray()
        }
        finished = true
    } finally {
        if (!finished) cancelReader(reader)
    }
    val output = ByteArray(size.toInt())
    var offset = 0
    chunks.forEach { chunk ->
        chunk.copyInto(output, offset)
        offset += chunk.size
    }
    return GunzipResult.Restored(output)
}

/**
 * 開始壓縮。
 *
 * @param input `Uint8Array`。
 * @return 壓縮結果的 `ReadableStreamDefaultReader`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun gzipReader(input: JsAny): JsAny = js("new Blob([input]).stream().pipeThrough(new CompressionStream('gzip')).getReader()")

/**
 * 開始解壓。
 *
 * @param input `Uint8Array`。
 * @return 解壓結果的 `ReadableStreamDefaultReader`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun gunzipReader(input: JsAny): JsAny = js("new Blob([input]).stream().pipeThrough(new DecompressionStream('gzip')).getReader()")

/**
 * 讀取下一塊輸出，把串流的失敗轉成一般結果。
 *
 * @param reader `ReadableStreamDefaultReader`。
 * @return 完成後為 `{ bytes }`，讀完時 `bytes` 為 null；失敗時為 `{ failure }`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun readChunk(reader: JsAny): Promise<JsAny> = js(
    """reader.read().then(
        (step) => ({ bytes: step.done ? null : step.value }),
        (error) => ({ failure: String(error?.message ?? error) })
    )""",
)

/**
 * 讀取 [readChunk] 的失敗訊息。
 *
 * @param step [readChunk] 的結果。
 * @return 失敗訊息；成功時為 null。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun failureMessage(step: JsAny): String? = js("step.failure ?? null")

/**
 * 讀取 [readChunk] 的輸出。
 *
 * @param step [readChunk] 的結果。
 * @return 這一塊的 `Uint8Array`；已讀完時為 null。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun chunkBytes(step: JsAny): JsAny? = js("step.bytes")

/**
 * 放棄剩下的輸出。串流已經失敗時沒有其他動作。
 *
 * @param reader `ReadableStreamDefaultReader`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun cancelReader(reader: JsAny): Unit = js("{ reader.cancel().catch(() => {}); }")
