package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證牌譜存放編碼的壓縮、有上限的解壓，以及損壞資料的判定。 */
class HistoryReplayPayloadCodecTest {
    /** 一般牌譜與含多位元組字元的內容壓縮後都能原樣還原。 */
    @Test
    fun `compressed replay restores the same text`() = runTest {
        listOf(
            "{\"rounds\":[[1,2,3],[4,5,6]],\"players\":[\"a\",\"b\"]}",
            "{\"name\":\"龍\",\"note\":\"東一局 😀\"}",
        ).forEach { json ->
            val stored = HistoryReplayPayloadCodec.compress(json)

            assertEquals(HistoryReplayPayloadRead.Found(json), HistoryReplayPayloadCodec.decompress(stored, json.encodeToByteArray().size))
        }
    }

    /** 依存放版本還原：目前版本照常解壓，其他版本（較新、零或負數）回報不支援，不嘗試解壓。 */
    @Test
    fun `decode selects the restore by storage version`() = runTest {
        val json = "{\"payload\":true}"
        val stored = HistoryReplayPayloadCodec.compress(json)
        val current = HistoryReplayPayloadCodec.FORMAT_VERSION

        assertEquals(HistoryReplayPayloadRead.Found(json), HistoryReplayPayloadCodec.decode(current, stored, LIMIT))
        listOf(current + 1, 0, -1).forEach { version ->
            assertEquals(HistoryReplayPayloadRead.Unsupported(version), HistoryReplayPayloadCodec.decode(version, stored, LIMIT))
        }
    }

    /** 解壓後剛好等於上限可讀，少一個位元組的上限即回報過大。 */
    @Test
    fun `limit applies to restored utf8 bytes`() = runTest {
        val json = "{\"name\":\"龍龍龍\"}"
        val bytes = json.encodeToByteArray().size
        val stored = HistoryReplayPayloadCodec.compress(json)

        assertEquals(HistoryReplayPayloadRead.Found(json), HistoryReplayPayloadCodec.decompress(stored, bytes))
        assertEquals(HistoryReplayPayloadRead.TooLarge, HistoryReplayPayloadCodec.decompress(stored, bytes - 1))
    }

    /** 壓縮比極高的資料以小上限解壓時停在上限，回報過大。 */
    @Test
    fun `highly compressible payload stops at the limit`() = runTest {
        val stored = HistoryReplayPayloadCodec.compress("x".repeat(BOMB_BYTES))
        assertTrue(stored.size < BOMB_LIMIT, "The fixture should be far smaller than the limit when stored")

        assertEquals(HistoryReplayPayloadRead.TooLarge, HistoryReplayPayloadCodec.decompress(stored, BOMB_LIMIT))
    }

    /** 不是單一完整的 gzip 成員、CRC 或長度不符，或解壓後不是有效 UTF-8 的資料都回報無法還原，各平台相同。 */
    @Test
    fun `damaged stored bytes are unreadable`() = runTest {
        val stored = HistoryReplayPayloadCodec.compress("{\"payload\":true}")
        val crcTampered = stored.copyOf().also { it[it.size - CRC_OFFSET_FROM_END] = (it[it.size - CRC_OFFSET_FROM_END] + 1).toByte() }
        val invalidUtf8 = gzip(byteArrayOf(0xC3.toByte(), 0x28))

        listOf(
            "{\"payload\":true}".encodeToByteArray(),
            ByteArray(0),
            stored.copyOf(stored.size - 4),
            crcTampered,
            stored.copyOf().also { it[it.size - 1] = 1 },
            stored.copyOf(stored.size / 2),
            stored + 0,
            stored + "trailing".encodeToByteArray(),
            stored + stored,
            invalidUtf8,
        ).forEach { damaged ->
            assertIs<HistoryReplayPayloadRead.Unreadable>(HistoryReplayPayloadCodec.decompress(damaged, LIMIT))
        }
    }

    /** 解壓途中被取消時停止，不回報成資料損壞。 */
    @Test
    fun `cancelling a restore is not reported as damage`() = runTest {
        val stored = HistoryReplayPayloadCodec.compress("x".repeat(BOMB_BYTES))
        var result: HistoryReplayPayloadRead? = null

        val restoring = launch {
            currentCoroutineContext().cancel()
            result = HistoryReplayPayloadCodec.decompress(stored, BOMB_BYTES)
        }
        restoring.join()

        assertTrue(restoring.isCancelled)
        assertNull(result)
    }

    /** 測試用大小常數。 */
    private companion object {
        /** 一般測試的解壓上限。 */
        const val LIMIT = 1024

        /** 高壓縮比資料解壓後的大小。 */
        const val BOMB_BYTES = 4 * 1024 * 1024

        /** 高壓縮比資料的解壓上限。 */
        const val BOMB_LIMIT = 64 * 1024

        /** gzip 尾端 CRC32 欄位起點距結尾的位元組數。 */
        const val CRC_OFFSET_FROM_END = 8
    }
}
