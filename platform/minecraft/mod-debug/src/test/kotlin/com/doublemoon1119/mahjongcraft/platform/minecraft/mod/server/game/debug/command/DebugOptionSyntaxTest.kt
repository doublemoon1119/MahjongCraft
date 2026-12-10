package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

/** 驗證開發指令 `[key=value,...]` 選項的解析與補全。 */
class DebugOptionSyntaxTest {
    /** 有固定名稱的選項。 */
    private val mode = DebugOption(key = "mode", values = DebugOptionValues.Choices(mapOf("fast" to 1, "slow" to 2)))

    /** 有範圍的數值選項。 */
    private val count = DebugOption(key = "count", values = DebugOptionValues.WholeNumber(range = 0..5, suggestions = listOf("0", "5")))

    /** 任意整數選項。 */
    private val seed = DebugOption(key = "seed", values = DebugOptionValues.AnyLong)

    /** 測試用語法。 */
    private val syntax = DebugOptionSyntax(listOf(mode, count, seed))

    /** 選項順序不限，空白可出現在符號前後，沒寫的選項沒有值。 */
    @Test
    fun `options parse in any order with spaces around symbols`() {
        val compact = parsed("[count=3,mode=slow]")
        val spaced = parsed("  [ mode = slow ,  count=3 ]  ")

        listOf(compact, spaced).forEach { options ->
            assertEquals(2, options[mode])
            assertEquals(3, options[count])
            assertNull(options[seed])
        }
        assertEquals(mapOf("count" to 7, "mode" to 14), compact.valueStarts)
    }

    /** 值後面的任何空白都結束這個值，與符號前後的空白一致。 */
    @Test
    fun `any whitespace ends a value`() {
        assertEquals(1, parsed("[mode=fast\u00A0]")[mode])
        assertEquals(1, parsed("[mode=fast\t,count=0]")[mode])
    }

    /** `[]` 表示不指定任何選項；負數與超出 Int 的整數可作為 Long 值。 */
    @Test
    fun `empty brackets and long values parse`() {
        assertNull(parsed("[]")[mode])
        assertNull(parsed("[ ]")[mode])
        assertEquals(-42L, parsed("[seed=-42]")[seed])
        assertEquals(5_000_000_000L, parsed("[seed=5000000000]")[seed])
    }

    /** 每種錯誤回報第一個問題與它的位置。 */
    @Test
    fun `malformed options report the first error and its position`() {
        assertEquals(DebugOptionError.ExpectedOpen(0), error(""))
        assertEquals(DebugOptionError.ExpectedOpen(1), error(" mode=fast"))
        assertEquals(DebugOptionError.ExpectedOption(1), error("["))
        assertEquals(DebugOptionError.ExpectedOption(11), error("[mode=fast,]"))
        assertEquals(DebugOptionError.ExpectedOption(1), error("[=fast]"))
        assertEquals(DebugOptionError.UnknownOption("speed", 1), error("[speed=fast]"))
        assertEquals(DebugOptionError.DuplicateOption("mode", 11), error("[mode=fast,mode=slow]"))
        assertEquals(DebugOptionError.ExpectedEquals("mode", 5), error("[mode]"))
        assertEquals(DebugOptionError.ExpectedEquals("mode", 5), error("[mode"))
        assertEquals(DebugOptionError.MissingValue("count", 7), error("[count=]"))
        assertEquals(DebugOptionError.MissingValue("count", 7), error("[count="))
        assertEquals(DebugOptionError.InvalidValue("mode", "quick", "fast | slow", 6), error("[mode=quick]"))
        assertEquals(DebugOptionError.InvalidValue("count", "6", "0..5", 7), error("[count=6]"))
        assertEquals(DebugOptionError.InvalidValue("count", "x", "0..5", 7), error("[count=x]"))
        assertEquals(DebugOptionError.InvalidValue("seed", "1.5", "${Long.MIN_VALUE}..${Long.MAX_VALUE}", 6), error("[seed=1.5]"))
        assertEquals(DebugOptionError.ExpectedSeparator(11), error("[mode=fast count=1]"))
        assertEquals(DebugOptionError.ExpectedSeparator(10), error("[mode=fast"))
        assertEquals(DebugOptionError.TrailingText(12), error("[mode=fast] x"))
        assertEquals(DebugOptionError.InvalidValue("count", "x", "0..5", 7), error("[count=x\u00A0]"))
    }

    /** 語法不接受重複或含不可用字元的選項名稱。 */
    @Test
    fun `option keys must be unique and use plain characters`() {
        assertFailsWith<IllegalArgumentException> { DebugOptionSyntax(listOf(mode, mode)) }
        assertFailsWith<IllegalArgumentException> { DebugOptionSyntax(listOf(DebugOption(key = "Mode", values = DebugOptionValues.AnyLong))) }
    }

    /** 補全依位置列出 `[`、尚未使用的選項名稱、值，以及完整值之後的 `,` 與 `]`。 */
    @Test
    fun `suggestions follow the position in the options`() {
        assertEquals(DebugOptionSuggestions(0, listOf(DebugOptionCandidate("["))), syntax.suggest(""))
        assertEquals(DebugOptionSuggestions(2, listOf(DebugOptionCandidate("["))), syntax.suggest("  "))
        assertEquals(
            expected = DebugOptionSuggestions(
                start = 1,
                candidates = listOf(
                    DebugOptionCandidate(text = "mode=", tooltip = "fast | slow"),
                    DebugOptionCandidate(text = "count=", tooltip = "0..5"),
                    DebugOptionCandidate(text = "seed=", tooltip = "${Long.MIN_VALUE}..${Long.MAX_VALUE}"),
                ),
            ),
            actual = syntax.suggest("[mo"),
        )
        assertEquals(listOf("count=", "seed="), syntax.suggest("[mode=fast, ").candidates.map { it.text })
        assertEquals(12, syntax.suggest("[mode=fast, ").start)
        assertEquals(DebugOptionSuggestions(6, listOf(DebugOptionCandidate("fast"), DebugOptionCandidate("slow"))), syntax.suggest("[mode=f"))
        assertEquals(listOf("fast", "slow", "fast,", "fast]"), syntax.suggest("[mode=fast").candidates.map { it.text })
        assertEquals(listOf("0", "5", "3]"), syntax.suggest("[mode=fast,seed=1,count=3").candidates.map { it.text }, "The last option has no following comma.")
        assertEquals(emptyList(), syntax.suggest("[seed=").candidates, "A seed has no suggested values.")
        assertEquals(emptyList(), syntax.suggest("[speed=").candidates, "An unknown option has no values to suggest.")
        assertEquals(DebugOptionSuggestions(11, emptyList()), syntax.suggest("[mode=fast]"))
    }

    /** 完整的值後面已有空白時，在空白之後只補 `,` 與 `]`；值不完整時不補。 */
    @Test
    fun `a space after a complete value suggests only the delimiters`() {
        assertEquals(DebugOptionSuggestions(11, listOf(DebugOptionCandidate(","), DebugOptionCandidate("]"))), syntax.suggest("[mode=fast "))
        assertEquals(DebugOptionSuggestions(9, emptyList()), syntax.suggest("[mode=fa "))
        assertEquals(listOf("]"), syntax.suggest("[mode=fast,seed=1,count=3  ").candidates.map { it.text })
    }

    /** 目前這一項之前已經不合語法，或在 `]` 之後時不補。 */
    @Test
    fun `suggestions stop when the text before the current entry is invalid`() {
        assertEquals(emptyList(), syntax.suggest("[mode=fast,mode=").candidates, "A duplicate option has no values to suggest.")
        assertEquals(emptyList(), syntax.suggest("[] [").candidates)
        assertEquals(emptyList(), syntax.suggest("[mode=quick,").candidates)
        assertEquals(emptyList(), syntax.suggest("[mode=fast,,").candidates)
        assertEquals(emptyList(), syntax.suggest("x[").candidates)
        assertEquals(emptyList(), syntax.suggest("[,").candidates)
        assertEquals(emptyList(), syntax.suggest("[,mode=").candidates)
    }

    /**
     * 解析並要求成功。
     *
     * @param text 選項文字。
     * @return 寫出的選項。
     */
    private fun parsed(text: String): ParsedDebugOptions = assertIs<DebugOptionParse.Parsed>(syntax.parse(text)).options

    /**
     * 解析並要求失敗。
     *
     * @param text 選項文字。
     * @return 第一個錯誤。
     */
    private fun error(text: String): DebugOptionError = assertIs<DebugOptionParse.Failed>(syntax.parse(text)).error
}
