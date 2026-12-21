package com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal

/**
 * 以 [lock] 為鎖執行 [block]，同一時間只有一個執行緒在同一個鎖內執行。
 *
 * 用於需要鎖住既有物件的情況，例如替一個可能同時被多處附加錯誤的例外加上 suppressed。只有一個執行緒的平台直接執行。
 *
 * @param T 結果型別。
 * @param lock 鎖。
 * @param block 在鎖內執行的工作。
 * @return [block] 的結果。
 */
expect inline fun <T> synchronizedOn(lock: Any, block: () -> T): T
