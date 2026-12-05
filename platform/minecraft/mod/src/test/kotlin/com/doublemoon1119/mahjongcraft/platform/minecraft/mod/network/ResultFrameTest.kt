package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import io.netty.buffer.Unpooled
import net.minecraft.network.FriendlyByteBuf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證結果頻道與局結算身分頻道的封包框架：欄位順序、上限與多餘位元組。 */
class ResultFrameTest {
    /** 一場對局的身分。 */
    private val match = ResultMatchKey(loadGeneration = 7, matchId = Uuid.random())

    /** 局結算身分寫出後原樣讀回。 */
    @Test
    fun `a round identity round-trips`() {
        val key = RoundResultKey(match, sequence = 3)

        assertEquals(key, readRoundResultIdentity(encodeRoundResultIdentity(key)))
    }

    /** 局結算身分後面多一個位元組或序號為負時丟棄，長度不足時拋出例外。 */
    @Test
    fun `a malformed round identity is rejected`() {
        assertNull(readRoundResultIdentity(encodeRoundResultIdentity(RoundResultKey(match, sequence = 0)).also { it.writeByte(1) }))
        assertNull(readRoundResultIdentity(encodeRoundResultIdentity(RoundResultKey(match, sequence = -1))))
        val short = FriendlyByteBuf(Unpooled.buffer()).also { it.writeLong(1) }
        assertFailsWith<RuntimeException> { readRoundResultIdentity(short) }
    }

    /** 結果封包先放場次身分，再放正文。 */
    @Test
    fun `a result frame round-trips`() {
        val frame = assertNotNull(encodeResultFrame(match, "{\"a\":1}", maxPayloadBytes = 64))

        assertEquals(match to "{\"a\":1}", readResultFrame(frame, maxPayloadBytes = 64))
    }

    /** 正文剛好在位元組上限時接受，多一個位元組時寫出端與讀取端都拒絕。 */
    @Test
    fun `the body limit is exact on both sides`() {
        val body = "界".repeat(4)
        val bytes = body.toByteArray(Charsets.UTF_8).size

        assertNotNull(encodeResultFrame(match, body, maxPayloadBytes = bytes))
        assertNull(encodeResultFrame(match, body, maxPayloadBytes = bytes - 1))
        assertEquals(match to body, readResultFrame(assertNotNull(encodeResultFrame(match, body, maxPayloadBytes = bytes)), maxPayloadBytes = bytes))
        assertNull(readResultFrame(assertNotNull(encodeResultFrame(match, body, maxPayloadBytes = bytes)), maxPayloadBytes = bytes - 1))
    }

    /** 正文後多一個位元組時丟棄。 */
    @Test
    fun `trailing bytes after the body are rejected`() {
        val frame = assertNotNull(encodeResultFrame(match, "{}", maxPayloadBytes = 64)).also { it.writeByte(1) }

        assertNull(readResultFrame(frame, maxPayloadBytes = 64))
    }

    /** 整個封包內容剛好 1 MiB 時接受，多一個位元組時寫出端拒絕，即使正文仍在字串字元上限內。 */
    @Test
    fun `the whole packet stays within the custom payload limit`() {
        val prefixBytes = 3
        val headerBytes = Long.SIZE_BYTES + 2 * Long.SIZE_BYTES
        val fitting = "a".repeat(MAX_CUSTOM_PAYLOAD_BYTES - headerBytes - prefixBytes)
        val frame = assertNotNull(encodeResultFrame(match, fitting, maxPayloadBytes = Int.MAX_VALUE))

        assertEquals(MAX_CUSTOM_PAYLOAD_BYTES, frame.readableBytes())
        assertNotNull(readResultFrame(frame, maxPayloadBytes = Int.MAX_VALUE))
        assertNull(encodeResultFrame(match, fitting + "a", maxPayloadBytes = Int.MAX_VALUE))
    }

    /** 沒有固定欄位的頻道（例如局結算正文）同樣以整個封包內容判定：剛好 1 MiB 時排入，多一個位元組時寫出端拒絕。 */
    @Test
    fun `a packet without a header stays within the custom payload limit`() {
        val prefixBytes = 3
        val fitting = "a".repeat(MAX_CUSTOM_PAYLOAD_BYTES - prefixBytes)

        assertEquals(MAX_CUSTOM_PAYLOAD_BYTES, assertNotNull(boundedPayload(fitting, maxPayloadBytes = null)).readableBytes())
        assertNull(boundedPayload(fitting + "a", maxPayloadBytes = null))
    }

    /** 收到超過 1 MiB 的封包內容時，讀取前就丟棄。 */
    @Test
    fun `an oversized packet is rejected before reading`() {
        val oversized = FriendlyByteBuf(Unpooled.buffer()).also { it.writeBytes(ByteArray(MAX_CUSTOM_PAYLOAD_BYTES + 1)) }

        assertNull(readResultFrame(oversized, maxPayloadBytes = Int.MAX_VALUE))
        assertEquals(MAX_CUSTOM_PAYLOAD_BYTES + 1, oversized.readableBytes())
    }
}
