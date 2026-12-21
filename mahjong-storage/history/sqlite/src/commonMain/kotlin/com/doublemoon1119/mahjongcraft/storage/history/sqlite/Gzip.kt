package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/**
 * 以預設壓縮等級把位元組壓成單一 gzip 成員。
 *
 * @param bytes 原始位元組。
 * @return gzip 資料。
 */
internal expect suspend fun gzip(bytes: ByteArray): ByteArray

/**
 * 在輸出大小上限內解壓單一 gzip 成員，各平台的判定相同。
 *
 * - 一邊解壓一邊累計輸出大小，超過上限立即停止；被取消時也停止。
 * - 解壓完成後核對尾端記錄的原始長度。成員之後多出的內容與這個長度不符時視為無法解壓；相符時得到的仍是通過 CRC 的完整內容。
 *
 * @param stored gzip 資料。
 * @param maximumBytes 解壓後的位元組上限，必須大於 0；剛好等於上限仍可還原。
 * @return 還原的位元組、超過上限，或資料無法解壓。
 */
internal suspend fun gunzip(stored: ByteArray, maximumBytes: Int): GunzipResult {
    val result = inflateGzip(stored, maximumBytes)
    if (result is GunzipResult.Restored && recordedLength(stored) != result.bytes.size) {
        return GunzipResult.Unreadable(IllegalStateException("gzip data does not end with the length of its content"))
    }
    return result
}

/**
 * 以平台提供的解壓功能，在輸出大小上限內解壓 gzip 資料並核對 CRC。
 *
 * 成員之後還有其他位元組時，各平台可能忽略、接續解壓或回報失敗；由 [gunzip] 統一判定。
 *
 * @param stored gzip 資料。
 * @param maximumBytes 解壓後的位元組上限，必須大於 0；剛好等於上限仍可還原。
 * @return 還原的位元組、超過上限，或資料無法解壓。
 */
internal expect suspend fun inflateGzip(stored: ByteArray, maximumBytes: Int): GunzipResult

/** [gunzip] 的結果。 */
internal sealed interface GunzipResult {
    /**
     * 完整還原且未超過上限。
     *
     * @property bytes 解壓後的位元組。
     */
    class Restored(val bytes: ByteArray) : GunzipResult

    /** 解壓後的大小超過上限；解壓在超過時停止。 */
    data object TooLarge : GunzipResult

    /**
     * 不是單一完整的 gzip 成員，或檢查碼不符。
     *
     * @property cause 解壓失敗的原因，只供診斷記錄。
     */
    class Unreadable(val cause: Exception) : GunzipResult
}

/**
 * 讀取 gzip 尾端記錄的原始長度（低位在前的 32 位元整數）。
 *
 * @param stored 已成功解壓的 gzip 資料，至少有完整的尾端。
 * @return 記錄的原始長度。
 */
private fun recordedLength(stored: ByteArray): Int = (0 until Int.SIZE_BYTES).fold(0) { length, index ->
    length or ((stored[stored.size - Int.SIZE_BYTES + index].toInt() and 0xFF) shl (index * Byte.SIZE_BITS))
}
