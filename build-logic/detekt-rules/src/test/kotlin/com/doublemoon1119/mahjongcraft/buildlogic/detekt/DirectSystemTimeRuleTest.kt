package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證系統時間規則：哪些讀取被回報、參數預設值與標明例外的宣告不回報。 */
class DirectSystemTimeRuleTest {
    /** 直接讀取系統時間各回報一次，訊息帶出型別與成員；完整限定名稱看最後一段型別名稱。 */
    @Test
    fun `reports direct system time reads`() {
        val findings = DirectSystemTimeRule().lint(
            content = """
            package sample

            fun use() {
                System.nanoTime()
                System.currentTimeMillis()
                kotlin.time.TimeSource.Monotonic.markNow()
                Clock.System.now()
                java.time.LocalDateTime.now()
                Util.getMillis()
                Calendar.getInstance()
                System.out.println()
            }
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                "`System.nanoTime`.",
                "`System.currentTimeMillis`.",
                "`TimeSource.Monotonic`.",
                "`Clock.System`.",
                "`LocalDateTime.now`.",
                "`Util.getMillis`.",
                "`Calendar.getInstance`.",
            ),
            findings.map { it.message.substringAfterLast(' ') },
        )
    }

    /** 參數的預設值是注入點，不回報；同一個參數之外的讀取照常回報。 */
    @Test
    fun `allows system clocks as parameter defaults`() {
        val findings = DirectSystemTimeRule().lint(
            content = """
            package sample

            class Timer(private val source: TimeSource = TimeSource.Monotonic, private val now: () -> Long = { System.nanoTime() }) {
                fun mark(fallback: Long = 0L) = fallback + System.nanoTime()
            }
            """.trimIndent(),
        )

        assertEquals(listOf("`System.nanoTime`."), findings.map { it.message.substringAfterLast(' ') })
    }

    /** 時鐘實作以 Suppress 標明後不回報。 */
    @Test
    fun `respects suppression on clock implementations`() {
        val findings = DirectSystemTimeRule().lint(
            content = """
            package sample

            @Suppress("DirectSystemTime")
            object SystemMonotonicClock {
                fun now() = System.nanoTime()
            }
            """.trimIndent(),
        )

        assertEquals(emptyList(), findings)
    }
}
