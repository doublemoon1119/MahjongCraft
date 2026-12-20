@file:OptIn(ExperimentalWasmJsInterop::class)

package com.doublemoon1119.mahjongcraft.flow.common.game.random

import org.kotlincrypto.macs.hmac.sha2.HmacSHA256
import kotlin.js.ExperimentalWasmJsInterop

internal actual fun secureRandomBytes(size: Int): ByteArray {
    val values = cryptoRandomValues(size)
    return ByteArray(size) { index -> byteAt(values, index).toByte() }
}

// WebCrypto 的 HMAC 只有非同步 API，所以這裡用純 Kotlin 的實作。
internal actual fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray = HmacSHA256(key).doFinal(message)

/**
 * 以 Web Crypto 的 `crypto.getRandomValues` 產生亂數位元組，瀏覽器與 Node 都提供。
 *
 * @param size 位元組數。
 * @return 填好亂數的 `Uint8Array`。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun cryptoRandomValues(size: Int): JsAny = js("globalThis.crypto.getRandomValues(new Uint8Array(size))")

/**
 * 讀取 `Uint8Array` 的一個元素。
 *
 * @param array `Uint8Array`。
 * @param index 索引。
 * @return 0 到 255 的值。
 */
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
private fun byteAt(array: JsAny, index: Int): Int = js("array[index]")
