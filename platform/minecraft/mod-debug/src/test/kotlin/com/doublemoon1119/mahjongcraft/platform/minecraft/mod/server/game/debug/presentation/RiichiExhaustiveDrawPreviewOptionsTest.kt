package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.DebugOptionParse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 驗證日麻流局結算預覽選項的對應與範圍。 */
class RiichiExhaustiveDrawPreviewOptionsTest {
    /** 沒寫的選項沿用預設：四人、全員不聽、沒有副露、沒有點數變動。 */
    @Test
    fun `omitted options use the defaults`() {
        assertEquals(RiichiExhaustiveDrawPreviewOptions(tenpai = 0, players = 4, melds = 0, score = 0), options("[]"))
        assertEquals(RiichiExhaustiveDrawPreviewOptions.DEFAULT.copy(tenpai = 2), options("[tenpai=2]"))
    }

    /** 每個選項對應到自己的欄位。 */
    @Test
    fun `every option maps to its own field`() {
        assertEquals(
            expected = RiichiExhaustiveDrawPreviewOptions(tenpai = 1, players = 3, melds = 2, score = 9_000),
            actual = options("[score=9000,melds=2,players=3,tenpai=1]"),
        )
    }

    /** 點數變動可以超過一般對局的範圍，只要最後一名的點數仍在 Int 範圍內。 */
    @Test
    fun `score accepts large deltas that keep the last place within Int`() {
        val largest = Int.MAX_VALUE - RiichiExhaustiveDrawPreviewOptions.HIGHEST_PREVIOUS_SCORE

        assertEquals(largest, options("[score=$largest]").score)
        assertIs<DebugOptionParse.Failed>(RiichiExhaustiveDrawPreviewOptions.SYNTAX.parse("[score=${largest + 1}]"))
        assertIs<DebugOptionParse.Failed>(RiichiExhaustiveDrawPreviewOptions.SYNTAX.parse("[melds=6]"))
        assertIs<DebugOptionParse.Failed>(RiichiExhaustiveDrawPreviewOptions.SYNTAX.parse("[players=1]"))
    }

    /**
     * 解析並套用預設。
     *
     * @param text 選項文字。
     * @return 預覽選項。
     */
    private fun options(text: String): RiichiExhaustiveDrawPreviewOptions = RiichiExhaustiveDrawPreviewOptions.of(assertIs<DebugOptionParse.Parsed>(RiichiExhaustiveDrawPreviewOptions.SYNTAX.parse(text)).options)
}
