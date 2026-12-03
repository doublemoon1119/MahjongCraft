package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證從無法解碼的回覆中各自讀出最上層欄位。 */
class RejectedReplyTest {
    /** 其他欄位不符合 DTO 時，仍讀得出最上層的識別碼與其他欄位。 */
    @Test
    fun `top-level fields are read from a reply whose other fields are invalid`() {
        val reply = RejectedReply.parse(raw = """{"requestId":"request-1","roundNumber":2,"entries":"not a list"}""", format = Json)

        assertEquals("request-1", reply?.requestId)
        assertEquals(2, reply?.field(name = "roundNumber", deserializer = Int.serializer()))
    }

    /** 不是 JSON 物件時讀不出任何欄位。 */
    @Test
    fun `nothing is read from malformed or non-object text`() {
        assertNull(RejectedReply.parse(raw = """{"requestId":""", format = Json))
        assertNull(RejectedReply.parse(raw = """["request-1"]""", format = Json))
    }

    /** 沒有這個欄位、型別不符或只在巢狀物件中時讀不出欄位。 */
    @Test
    fun `missing, mistyped or nested fields are not read`() {
        assertNull(RejectedReply.parse(raw = """{"entries":[]}""", format = Json)?.requestId)
        assertNull(RejectedReply.parse(raw = """{"requestId":1}""", format = Json)?.requestId)
        assertNull(RejectedReply.parse(raw = """{"nested":{"requestId":"request-1"}}""", format = Json)?.requestId)
        assertNull(RejectedReply.parse(raw = """{"roundNumber":"two"}""", format = Json)?.field(name = "roundNumber", deserializer = Int.serializer()))
    }
}
