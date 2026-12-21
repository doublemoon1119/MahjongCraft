@file:OptIn(ExperimentalWasmJsInterop::class)

package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlin.js.ExperimentalWasmJsInterop

/**
 * 把位元組複製成 `Uint8Array`。
 *
 * @return 內容相同的 `Uint8Array`。
 */
internal fun ByteArray.toUint8Array(): JsAny {
    val array = newUint8Array(size)
    forEachIndexed { index, byte -> setByte(array, index, byte.toInt() and 0xFF) }
    return array
}

/**
 * 把 `Uint8Array` 複製成位元組。
 *
 * @return 內容相同的位元組。
 */
internal fun JsAny.uint8ArrayToByteArray(): ByteArray = ByteArray(uint8ArrayLength(this)) { index -> byteAt(this, index).toByte() }

/**
 * 讀取 `Uint8Array` 的長度。
 *
 * @param array `Uint8Array`。
 * @return 元素數。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
internal fun uint8ArrayLength(array: JsAny): Int = js("array.length")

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
