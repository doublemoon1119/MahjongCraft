package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證從無法解碼的回覆中只讀出要求識別碼。 */
class RejectedRequestIdTest {
    /** 其他欄位不符合 DTO 時，仍讀得出最上層的字串識別碼。 */
    @Test
    fun `the request id is read from a reply whose other fields are invalid`() {
        assertEquals("request-1", rejectedRequestId("""{"requestId":"request-1","entries":"not a list"}"""))
    }

    /** 不是 JSON、不是物件、沒有識別碼或識別碼不是字串時讀不出識別碼。 */
    @Test
    fun `no request id is read from malformed or unrelated text`() {
        assertNull(rejectedRequestId("""{"requestId":"""))
        assertNull(rejectedRequestId("""["request-1"]"""))
        assertNull(rejectedRequestId("""{"entries":[]}"""))
        assertNull(rejectedRequestId("""{"requestId":1}"""))
        assertNull(rejectedRequestId("""{"nested":{"requestId":"request-1"}}"""))
    }
}
