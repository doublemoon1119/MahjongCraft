package com.doublemoon1119.mahjongcraft.storage.history.sqlite

/**
 * `history_replay.payload` 的存放編碼：Replay JSON 的 UTF-8 位元組以 gzip（預設壓縮等級）壓縮後存成 BLOB。
 *
 * - 寫入時在 `history_replay.format_version` 記錄 [FORMAT_VERSION]；讀取時以該欄的版本選擇還原方式。
 * - 解壓時累計輸出大小，超過上限立即停止。gzip 尾端記錄的原始長度只在解壓後用來核對，不依它預先配置緩衝區。
 */
object HistoryReplayPayloadCodec {
    /** 目前寫入的存放版本：gzip 壓縮的 UTF-8 JSON。 */
    const val FORMAT_VERSION: Int = 1

    /**
     * 依存放版本在解壓後大小上限內還原 Replay JSON。
     *
     * @param formatVersion 資料列記錄的存放版本。
     * @param stored 資料庫中的存放位元組。
     * @param maximumBytes 解壓後 UTF-8 位元組上限。
     * @return 還原結果；這個版本的程式不認得的存放版本為 [HistoryReplayPayloadRead.Unsupported]，不嘗試還原。
     */
    suspend fun decode(formatVersion: Int, stored: ByteArray, maximumBytes: Int): HistoryReplayPayloadRead = when (formatVersion) {
        FORMAT_VERSION -> decompress(stored, maximumBytes)
        else -> HistoryReplayPayloadRead.Unsupported(formatVersion)
    }

    /**
     * 把 Replay JSON 壓縮成存放格式。
     *
     * @param json Replay JSON 文字。
     * @return gzip 壓縮後的位元組。
     */
    suspend fun compress(json: String): ByteArray = gzip(json.encodeToByteArray())

    /**
     * 在解壓後大小上限內還原 Replay JSON。
     *
     * @param stored 資料庫中的存放位元組。
     * @param maximumBytes 解壓後 UTF-8 位元組上限。
     * @return 還原的文字。解壓後超過上限時為 [HistoryReplayPayloadRead.TooLarge]。不是單一完整的 gzip 成員、CRC 不符
     *   或不是有效 UTF-8 時為 [HistoryReplayPayloadRead.Unreadable]。
     */
    suspend fun decompress(stored: ByteArray, maximumBytes: Int): HistoryReplayPayloadRead {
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
