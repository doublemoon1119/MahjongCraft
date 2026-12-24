package com.doublemoon1119.mahjongcraft.rules.guobiao.flow

import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanResult
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueResult
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證國標麻將大牌展示理由的挑選與排序。 */
class GuobiaoWinCelebrationCueResolverTest {
    /** 同時成立多個大牌時，全部列出且依展示優先序排列，與番種在結果中的順序無關。 */
    @Test
    fun `lists every big hand in priority order`() {
        val cues = GuobiaoWinCelebrationCueResolver.resolve(result(GuobiaoFanType.AllHonors, GuobiaoFanType.BigFourWinds))

        assertEquals(
            expected = listOf("mahjongcraft:guobiao/big_hand/big_four_winds", "mahjongcraft:guobiao/big_hand/all_honors"),
            actual = cues,
        )
    }

    /** 64 番以上的番種都有展示，48 番以下都沒有。 */
    @Test
    fun `every fan of sixty four or more has a cue`() {
        assertEquals(GuobiaoFanType.entries.filter { it.fan >= 64 }, GuobiaoWinCelebrationCueIds.bigHandTypes)
        assertEquals(emptyList(), GuobiaoWinCelebrationCueResolver.resolve(result(GuobiaoFanType.QuadrupleChow, GuobiaoFanType.FullFlush)))
    }

    /** 其他規則的計算結果不屬於國標麻將，不展示。 */
    @Test
    fun `ignores other rule results`() {
        assertEquals(emptyList(), GuobiaoWinCelebrationCueResolver.resolve(object : HandValueResult {}))
    }

    /** 只含指定番種的計番結果。 */
    private fun result(vararg types: GuobiaoFanType): GuobiaoHandValueResult = GuobiaoHandValueResult(
        isWinningHand = true,
        fanResults = types.map { GuobiaoFanResult(it, count = 1) },
        shape = null,
    )
}
