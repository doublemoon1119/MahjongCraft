package com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證 [RiichiHandLimit] 由翻數與符數判斷級距。 */
class RiichiHandLimitTest {
    /** 五翻以上依翻數分級，四翻以下只有基本點達到 2000 才是滿貫。 */
    @Test
    fun `limits follow han and the capped basic points`() {
        val expected = mapOf(
            (3 to 60) to null,
            (3 to 70) to RiichiHandLimit.MANGAN,
            (4 to 30) to null,
            (4 to 40) to RiichiHandLimit.MANGAN,
            (5 to 20) to RiichiHandLimit.MANGAN,
            (6 to 30) to RiichiHandLimit.HANEMAN,
            (7 to 30) to RiichiHandLimit.HANEMAN,
            (8 to 30) to RiichiHandLimit.BAIMAN,
            (10 to 30) to RiichiHandLimit.BAIMAN,
            (11 to 30) to RiichiHandLimit.SANBAIMAN,
            (13 to 30) to RiichiHandLimit.COUNTED_YAKUMAN,
        )

        assertEquals(expected, expected.keys.associateWith { (han, fu) -> RiichiHandLimit.of(han, fu) })
    }
}
