package com.doublemoon1119.mahjongcraft.buildlogic.verification

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證從原始碼讀取 `@RemoveIn` 標記，以及判斷版本是否到期。 */
class PendingRemovalsTest {
    /** 具名參數、換行、指定對象與完整名稱的寫法都讀得到，行號指向標記。註解中提到的標記不算。 */
    @Test
    fun `reads markers in every form and skips comments`() {
        val source = """
            /** Uses @RemoveIn("0.1.0", "not a marker"). */
            @RemoveIn("0.5.0", "Reject it.")
            fun first() = "// not a comment"

            // @RemoveIn("0.1.0", "not a marker")
            @com.example.RemoveIn(
                version = "0.6.0",
                action = "Remove \"old\" data.",
            )
            class Second(@property:RemoveIn("1.0.0", "Drop it.") val third: Int)
        """.trimIndent()

        assertEquals(
            expected = listOf(
                PendingRemoval(line = 2, version = "0.5.0", action = "Reject it."),
                PendingRemoval(line = 6, version = "0.6.0", action = "Remove \\\"old\\\" data."),
                PendingRemoval(line = 10, version = "1.0.0", action = "Drop it."),
            ),
            actual = pendingRemovals(source),
        )
    }

    /** 標記自己的宣告、一般的匯入與字串裡的範例不算。群組寫法照樣讀得到，匯入時改名則列為讀不出來。 */
    @Test
    fun `tells uses from other mentions of the name`() {
        val quotes = "\"".repeat(3)
        val source = """
            import com.example.RemoveIn
            import com.example.RemoveIn as Later
            annotation class RemoveIn(val version: String, val action: String)
            val sample = $quotes@RemoveIn("0.1.0", "Sample.")$quotes
            @[RemoveIn("0.5.0", "Drop it.")] val old = 1
        """.trimIndent()

        assertEquals(
            expected = listOf(PendingRemoval(line = 2, version = null, action = ""), PendingRemoval(line = 5, version = "0.5.0", action = "Drop it.")),
            actual = pendingRemovals(source),
        )
    }

    /** 使用常數、版本不完整或沒有說明的標記讀不出參數，但仍列出來，不會被略過。 */
    @Test
    fun `keeps markers whose arguments cannot be read`() {
        val source = "@RemoveIn(VERSION, \"Remove it.\") val a = 1\n@RemoveIn(\"0.5\", \"Remove it.\") val b = 1\n@RemoveIn(\"0.5.0\", \"\") val c = 1\n"

        assertEquals(listOf(1, 2, 3), pendingRemovals(source).map { it.line })
        assertTrue(pendingRemovals(source).all { it.version == null })
    }

    /** 開發中的版本就算到期，之前的版本還沒到。 */
    @Test
    fun `is due from the development version on`() {
        val removal = PendingRemoval(line = 1, version = "0.5.0", action = "Remove it.")

        assertFalse(removal.isDue("0.4.1-SNAPSHOT"))
        assertFalse(removal.isDue("0.4.12"))
        assertTrue(removal.isDue("0.5.0-SNAPSHOT"))
        assertTrue(removal.isDue("0.5.0"))
        assertTrue(removal.isDue("0.10.0"))
        assertTrue(removal.isDue("1.0.0"))
    }
}
