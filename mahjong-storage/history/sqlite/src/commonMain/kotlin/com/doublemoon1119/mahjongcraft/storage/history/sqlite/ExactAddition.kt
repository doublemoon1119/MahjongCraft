package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/**
 * 相加兩個位元組數。結果超出範圍時失敗，不回傳錯誤的大小。
 *
 * @param first 第一個數。
 * @param second 第二個數。
 * @return 總和。
 * @throws ArithmeticException 總和超出 64 位元整數時。
 */
internal fun addExact(first: Long, second: Long): Long {
    val sum = first + second
    // 兩個同號的數相加得到相反的符號時已經溢位。
    if (((first xor sum) and (second xor sum)) < 0L) throw ArithmeticException("Byte count is out of range")
    return sum
}
