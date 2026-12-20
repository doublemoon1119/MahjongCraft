package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import kotlin.test.Test
import kotlin.test.assertEquals

/** 用戶端回報的版本可以暫時替換，也可以恢復。 */
class ReportedClientVersionTest {
    /** 沒有替換時回報實際版本；替換後回報替換的版本；清除後恢復。 */
    @Test
    fun `a replacement applies until it is cleared`() {
        val reported = ReportedClientVersion("0.4.0")
        assertEquals("0.4.0", reported.version)

        reported.replace("0.3.0")
        assertEquals("0.3.0", reported.version)

        reported.replace(null)
        assertEquals("0.4.0", reported.version)
    }
}
