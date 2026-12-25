package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 香港麻將的可調設定與固定值。 */
class HongKongRuleConfigTest {
    /** 預設 3 番起糊、使用花牌、包牌、不連莊、只有一家食糊，打一局，全銃半辣上。 */
    @Test
    fun `the defaults follow the standard rules`() {
        val config = HongKongRuleConfig()

        assertEquals(3, config.minimumWinConstraint)
        assertEquals(true, config.useFlowerTiles)
        assertEquals(true, config.liability)
        assertEquals(false, config.dealerRepeats)
        assertEquals(RonResolution.NEAREST_WINNER, config.multiRonPolicy.doubleRonResolution)
        assertEquals(1, config.scheduledRoundCount)
        assertEquals(0, config.scoreConfig.initialScore)
        assertEquals(HongKongScoreConfig(HongKongDiscardPayment.DiscarderOnly, HongKongPointScale.HalfSpicy), config.scoreConfig)
        assertEquals(listOf(1, 4, 8, 16), HongKongGameLength.entries.map { it.totalRounds })
    }

    /** 開啟後，兩人或三人食同一張牌時都算。 */
    @Test
    fun `multiple winners can be allowed`() {
        val policy = HongKongRuleConfig(multipleWinners = true).multiRonPolicy

        assertEquals(RonResolution.ALL_WINNERS, policy.doubleRonResolution)
        assertEquals(RonResolution.ALL_WINNERS, policy.tripleRonResolution)
    }

    /** 起糊番數可以調低到 1，不能調高。 */
    @Test
    fun `the minimum fan can only be lowered`() {
        HongKongRuleConfig(minimumWinConstraint = 1)
        assertFailsWith<IllegalArgumentException> { HongKongRuleConfig(minimumWinConstraint = 0) }
        assertFailsWith<IllegalArgumentException> { HongKongRuleConfig(minimumWinConstraint = 4) }
    }
}
