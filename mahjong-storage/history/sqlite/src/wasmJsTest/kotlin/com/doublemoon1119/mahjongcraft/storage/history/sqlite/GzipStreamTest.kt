@file:OptIn(ExperimentalWasmJsInterop::class)

package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證讀取壓縮串流時的收尾。 */
class GzipStreamTest {
    /** 等待下一塊內容時被取消，也會放棄串流，不留下讀到一半的串流。 */
    @Test
    fun `cancelling while waiting for a chunk gives up the stream`() = runTest {
        val reader = stalledReader()
        val reading = launch(start = CoroutineStart.UNDISPATCHED) { readAll(reader, Int.MAX_VALUE) }
        assertFalse(isGivenUp(reader))

        reading.cancel()
        reading.join()

        assertTrue(isGivenUp(reader))
    }
}

/**
 * 建立一個永遠等不到下一塊內容的讀取器。
 *
 * @return 有 `read` 與 `cancel` 的物件。
 */
private fun stalledReader(): JsAny = js("({ givenUp: false, read() { return new Promise(() => {}); }, cancel() { this.givenUp = true; return Promise.resolve(); } })")

/**
 * 讀取器是否已經被放棄。
 *
 * @param reader [stalledReader] 建立的讀取器。
 * @return 已呼叫 `cancel` 時為 true。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun isGivenUp(reader: JsAny): Boolean = js("reader.givenUp")
