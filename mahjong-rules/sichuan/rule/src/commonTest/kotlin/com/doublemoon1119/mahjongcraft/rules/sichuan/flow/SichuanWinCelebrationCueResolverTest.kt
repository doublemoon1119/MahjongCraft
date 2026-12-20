package com.doublemoon1119.mahjongcraft.rules.sichuan.flow

import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanResult
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueResult
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證四川麻將大牌展示理由的挑選與排序。 */
class SichuanWinCelebrationCueResolverTest {
    /** 同時成立多個大牌時，全部列出且依展示優先序排列，與番種在結果中的順序無關。 */
    @Test
    fun `lists every big hand in priority order`() {
        val cues = SichuanWinCelebrationCueResolver.resolve(result(SichuanFanType.FULL_FLUSH_SEVEN_PAIRS, SichuanFanType.HEAVENLY_WIN))

        assertEquals(
            expected = listOf("mahjongcraft:sichuan/big_hand/heavenly_win", "mahjongcraft:sichuan/big_hand/full_flush_seven_pairs"),
            actual = cues,
        )
    }

    /** 沒有大牌番種的和牌不展示，例如清碰。 */
    @Test
    fun `ignores hands without a big hand`() {
        assertEquals(emptyList(), SichuanWinCelebrationCueResolver.resolve(result(SichuanFanType.FULL_FLUSH_ALL_PUNGS, SichuanFanType.ROOT)))
    }

    /** 其他規則的計算結果不屬於四川麻將，不展示。 */
    @Test
    fun `ignores other rule results`() {
        assertEquals(emptyList(), SichuanWinCelebrationCueResolver.resolve(object : HandValueResult {}))
    }

    private fun result(vararg types: SichuanFanType): SichuanHandValueResult = SichuanHandValueResult(
        isWinningHand = true,
        fans = types.map(::SichuanFanResult),
        rawFan = types.sumOf { it.fan },
        totalFan = types.sumOf { it.fan },
    )
}
