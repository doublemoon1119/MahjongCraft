package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import dev.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證自動測試時限規則：哪些套件受檢查、哪些呼叫被回報、怎麼標明例外。 */
class AutotestTimedWaitRuleTest {
    /** 自動測試套件中的時限與實際時間暫停各回報一次，訊息帶出函式名稱。 */
    @Test
    fun `reports timed calls in autotest packages`() {
        val findings = AutotestTimedWaitRule().lint(
            content = """
            package sample.client.debug.autotest

            suspend fun use() {
                withTimeoutOrNull(1000) { }
                delay(50)
                Thread.sleep(50)
                waitUntil { true }
            }
            """.trimIndent(),
        )

        assertEquals(listOf("`withTimeoutOrNull`.", "`delay`.", "`sleep`."), findings.map { it.message.substringAfterLast(' ') })
    }

    /** 展示場景的套件同樣受檢查。 */
    @Test
    fun `reports timed calls in showcase packages`() {
        val findings = AutotestTimedWaitRule().lint(content = "package sample.client.debug.showcase\n\nsuspend fun use() = withTimeout(1000) { }")

        assertEquals(1, findings.size)
    }

    /** 以別名匯入的函式依原本的名稱回報。 */
    @Test
    fun `reports timed calls imported under an alias`() {
        val findings = AutotestTimedWaitRule().lint(
            content = """
            package sample.debug.autotest

            import kotlinx.coroutines.delay as pause

            suspend fun use() = pause(50)
            """.trimIndent(),
        )

        assertEquals(listOf("`delay`."), findings.map { it.message.substringAfterLast(' ') })
    }

    /** 其他套件不檢查，包括名稱只是開頭相同的套件。 */
    @Test
    fun `ignores other packages`() {
        val findings = AutotestTimedWaitRule().lint(
            content = "package sample.debug.autotesting\n\nsuspend fun use() = withTimeout(1000) { }",
        )

        assertEquals(emptyList(), findings)
    }

    /** 以規則名稱標明的例外不回報。 */
    @Test
    fun `honours suppression by rule name`() {
        val findings = AutotestTimedWaitRule().lint(
            content = """
            package sample.debug.autotest

            @Suppress("AutotestTimedWait")
            suspend fun pause() = delay(50)
            """.trimIndent(),
        )

        assertEquals(emptyList(), findings)
    }
}
