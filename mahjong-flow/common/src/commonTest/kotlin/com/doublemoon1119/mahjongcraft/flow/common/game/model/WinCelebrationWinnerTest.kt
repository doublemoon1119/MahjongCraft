package com.doublemoon1119.mahjongcraft.flow.common.game.model

import kotlin.test.Test
import kotlin.test.assertFailsWith

/** [WinCelebrationWinner.requireValidCueIds] 的展示理由 ID 格式檢查。 */
class WinCelebrationWinnerTest {
    /** 不重複的 namespaced ID 與空清單都合格，不要求有對應的展示。 */
    @Test
    fun `accepts distinct namespaced cue ids`() {
        WinCelebrationWinner.requireValidCueIds(emptyList())
        WinCelebrationWinner.requireValidCueIds(listOf("test:first", "test:second/without_showcase"))
    }

    /** 空白、沒有命名空間或格式錯誤的 ID 都不合格。 */
    @Test
    fun `rejects cue ids that are not namespaced`() {
        listOf("", " ", "big_four_winds", "Test:upper", "test:has space").forEach { cueId ->
            assertFailsWith<IllegalArgumentException>(cueId) { WinCelebrationWinner.requireValidCueIds(listOf(cueId)) }
        }
    }

    /** 同一位贏家的展示理由不能重複。 */
    @Test
    fun `rejects repeated cue ids`() {
        assertFailsWith<IllegalArgumentException> { WinCelebrationWinner.requireValidCueIds(listOf("test:cue", "test:cue")) }
    }
}
