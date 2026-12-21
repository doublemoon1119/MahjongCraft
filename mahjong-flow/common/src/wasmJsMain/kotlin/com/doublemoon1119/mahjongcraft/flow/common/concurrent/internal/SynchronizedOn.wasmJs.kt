package com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal

/** wasmJs 只有一個執行緒，不需要鎖。 */
actual inline fun <T> synchronizedOn(lock: Any, block: () -> T): T = block()
