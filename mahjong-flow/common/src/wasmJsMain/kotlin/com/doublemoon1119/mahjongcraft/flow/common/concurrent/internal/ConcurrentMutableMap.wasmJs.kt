package com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal

/** wasmJs 只有一個執行緒，一般的 Map 就滿足單一鍵操作的原子性。 */
actual fun <K : Any, V : Any> concurrentMutableMap(): MutableMap<K, V> = LinkedHashMap()
