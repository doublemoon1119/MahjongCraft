@file:OptIn(ExperimentalWasmJsInterop::class)

package com.doublemoon1119.mahjongcraft.format.testing

import kotlin.js.ExperimentalWasmJsInterop

// wasmJs 的測試在 Node 上執行，環境變數在 process.env。
@Suppress("UNUSED_PARAMETER") // 參數由 js() 內的程式碼使用。
internal actual fun environmentVariable(name: String): String? = js("globalThis.process?.env?.[name] ?? null")
