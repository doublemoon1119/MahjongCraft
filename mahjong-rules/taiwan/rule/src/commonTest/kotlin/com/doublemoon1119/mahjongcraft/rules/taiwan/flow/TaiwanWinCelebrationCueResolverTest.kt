package com.doublemoon1119.mahjongcraft.rules.taiwan.flow

import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.scoring.TaiwanHandValueResult
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiResult
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiType
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證台灣麻將大牌展示理由的挑選與排序。 */
class TaiwanWinCelebrationCueResolverTest {
    /** 同時成立多個大牌時，全部列出且依展示優先序排列，與台種在結果中的順序無關。 */
    @Test
    fun `lists every big hand in priority order`() {
        val result = result(TaiwanTaiType.FullFlush to 8, TaiwanTaiType.BigDragons to 8, TaiwanTaiType.HeavenlyWin to 24)

        val cues = TaiwanWinCelebrationCueResolver.resolve(result)

        assertEquals(
            expected = listOf(
                "mahjongcraft:taiwan/big_hand/heavenly_win",
                "mahjongcraft:taiwan/big_hand/big_dragons",
                "mahjongcraft:taiwan/big_hand/full_flush",
            ),
            actual = cues,
        )
    }

    /** 沒有大牌台種的和牌不展示。 */
    @Test
    fun `ignores hands without a big hand`() {
        assertEquals(emptyList(), TaiwanWinCelebrationCueResolver.resolve(result(TaiwanTaiType.HalfFlush to 4, TaiwanTaiType.SelfDraw to 1)))
    }

    /** 其他規則的計算結果不屬於台灣麻將，不展示。 */
    @Test
    fun `ignores other rule results`() {
        assertEquals(emptyList(), TaiwanWinCelebrationCueResolver.resolve(object : HandValueResult {}))
    }

    private fun result(vararg tai: Pair<TaiwanTaiType, Int>): TaiwanHandValueResult = TaiwanHandValueResult(
        isWinningHand = true,
        taiResults = tai.map { (type, value) -> TaiwanTaiResult(type, value) },
        totalTai = tai.sumOf { it.second },
        decomposition = null,
    )
}
