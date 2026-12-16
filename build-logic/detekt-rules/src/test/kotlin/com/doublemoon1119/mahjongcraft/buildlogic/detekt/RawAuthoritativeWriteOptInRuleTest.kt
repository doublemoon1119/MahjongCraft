package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證直接寫入權威狀態的 opt-in 規則：回報原始碼自行取得 opt-in 或壓掉錯誤，允許 flow server 標上標記。 */
class RawAuthoritativeWriteOptInRuleTest {
    /** `@OptIn` 與 `@file:OptIn` 使用標記各回報一次，包括以別名匯入的標記與具名陣列參數中的標記。 */
    @Test
    fun `reports opting in through OptIn`() {
        val findings = RawAuthoritativeWriteOptInRule().lint(
            content = """
            @file:OptIn(com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite::class)

            package sample.platform

            import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite as Raw

            @OptIn(Raw::class)
            fun write() = Unit

            @OptIn(markerClass = [ExperimentalStdlibApi::class, Raw::class])
            fun named() = Unit

            @OptIn(markerClass = [Raw /* marker */ ::class])
            fun commented() = Unit

            @OptIn(ExperimentalStdlibApi::class)
            fun other() = Unit
            """.trimIndent(),
        )

        assertEquals(4, findings.size)
    }

    /** flow server 之外直接標上標記時回報。 */
    @Test
    fun `reports propagating the marker outside the flow server`() {
        val findings = RawAuthoritativeWriteOptInRule().lint(
            content = """
            package sample.platform

            import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite

            @RawAuthoritativeWrite
            fun write() = Unit
            """.trimIndent(),
        )

        assertEquals(1, findings.size)
    }

    /** flow server 標上標記是宣告原始寫入，不回報。 */
    @Test
    fun `allows the flow server to mark raw writes`() {
        val findings = RawAuthoritativeWriteOptInRule().lint(
            content = """
            package com.doublemoon1119.mahjongcraft.flow.server.state

            @RawAuthoritativeWrite
            fun write() = Unit
            """.trimIndent(),
        )

        assertEquals(emptyList(), findings)
    }

    /** 壓掉 opt-in 錯誤時回報，其他壓掉不回報。壓掉這條規則本身由建置的檢查工作掃描原始碼抓出。 */
    @Test
    fun `reports suppressing opt-in errors`() {
        val findings = RawAuthoritativeWriteOptInRule().lint(
            content = """
            @file:Suppress("OPT_IN_USAGE_ERROR")

            package sample.platform

            @Suppress("OPT_IN_OVERRIDE_ERROR")
            fun a() = Unit

            @Suppress("UNUSED_PARAMETER")
            fun c(unused: Int) = Unit
            """.trimIndent(),
        )

        assertEquals(2, findings.size)
    }
}
