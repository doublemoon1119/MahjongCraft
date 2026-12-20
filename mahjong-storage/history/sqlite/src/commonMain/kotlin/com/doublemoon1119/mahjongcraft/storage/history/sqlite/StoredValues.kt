package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/**
 * 把資料庫中限定為 32 位元的整數欄位轉回 [Int]。
 *
 * @return 同一個值。
 * @throws IllegalStateException 值超出 [Int] 範圍時；資料表的 CHECK 限制使這只在檔案被外部改壞時發生。
 */
internal fun Long.toStoredInt(): Int {
    check(this in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) { "Stored integer $this is outside the 32-bit range" }
    return toInt()
}

/**
 * 把資料庫中以 0／1 保存的布林欄位轉回 [Boolean]。
 *
 * @return 1 時為 `true`，0 時為 `false`。
 * @throws IllegalStateException 值不是 0 或 1 時；只有檔案被外部改壞時發生。
 */
internal fun Long.toStoredBoolean(): Boolean = when (this) {
    0L -> false
    1L -> true
    else -> error("Stored boolean $this is neither 0 nor 1")
}

/**
 * 把布林值轉成資料庫中保存的 0／1。
 *
 * @return `true` 時為 1，`false` 時為 0。
 */
internal fun Boolean.toStoredInteger(): Long = if (this) 1L else 0L
