package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/**
 * 以預設壓縮等級把位元組壓成單一 gzip 成員。
 *
 * @param bytes 原始位元組。
 * @return gzip 資料。
 */
internal expect fun gzip(bytes: ByteArray): ByteArray

/**
 * 在輸出大小上限內解壓 gzip 資料。
 *
 * @param stored gzip 資料。
 * @param maximumBytes 解壓後的位元組上限，必須大於 0；剛好等於上限仍可還原。
 * @return 還原的位元組、超過上限，或資料無法解壓。
 */
internal expect fun gunzip(stored: ByteArray, maximumBytes: Int): GunzipResult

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
     * 不是完整的 gzip 資料，或檢查碼不符。
     *
     * @property cause 解壓失敗的原因，只供診斷記錄。
     */
    class Unreadable(val cause: Exception) : GunzipResult
}
