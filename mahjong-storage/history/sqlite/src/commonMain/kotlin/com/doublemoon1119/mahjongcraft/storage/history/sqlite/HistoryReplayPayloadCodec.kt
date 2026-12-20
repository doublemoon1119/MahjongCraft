package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/**
 * `history_replay.payload` 的存放編碼：Replay JSON 的 UTF-8 位元組以 gzip（預設壓縮等級）壓縮後存成 BLOB。
 *
 * 解壓時累計輸出大小，超過上限立即停止。不採信 gzip 尾端記錄的原始長度，也不依該長度預先配置緩衝區。
 */
object HistoryReplayPayloadCodec {
    /**
     * 把 Replay JSON 壓縮成存放格式。
     *
     * @param json Replay JSON 文字。
     * @return gzip 壓縮後的位元組。
     */
    fun compress(json: String): ByteArray = gzip(json.encodeToByteArray())

    /**
     * 在解壓後大小上限內還原 Replay JSON。
     *
     * @param stored 資料庫中的存放位元組。
     * @param maximumBytes 解壓後 UTF-8 位元組上限。
     * @return 還原的文字。解壓後超過上限時為 [HistoryReplayPayloadRead.TooLarge]。不是完整 gzip 資料、CRC 不符或不是
     *   有效 UTF-8 時為 [HistoryReplayPayloadRead.Unreadable]。
     */
    fun decompress(stored: ByteArray, maximumBytes: Int): HistoryReplayPayloadRead {
        require(maximumBytes > 0) { "History replay size limit must be positive" }
        return when (val restored = gunzip(stored, maximumBytes)) {
            GunzipResult.TooLarge -> HistoryReplayPayloadRead.TooLarge
            is GunzipResult.Unreadable -> HistoryReplayPayloadRead.Unreadable(restored.cause)
            is GunzipResult.Restored -> try {
                HistoryReplayPayloadRead.Found(restored.bytes.decodeToString(throwOnInvalidSequence = true))
            } catch (error: CharacterCodingException) {
                HistoryReplayPayloadRead.Unreadable(error)
            }
        }
    }
}
