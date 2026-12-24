package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 國標麻將的可調設定與固定值。 */
class GuobiaoRuleConfigTest {
    /** 預設起和 8 番、使用花牌、打一局。每人從 0 分開始。 */
    @Test
    fun `the defaults follow the standard rules`() {
        val config = GuobiaoRuleConfig()

        assertEquals(8, config.minimumWinConstraint)
        assertEquals(true, config.useFlowerTiles)
        assertEquals(false, config.canKeepFlowers)
        assertEquals(true, config.copy(optionalFlowerReplacement = true).canKeepFlowers)
        assertEquals(false, config.copy(useFlowerTiles = false, optionalFlowerReplacement = true).canKeepFlowers)
        assertEquals(1, config.scheduledRoundCount)
        assertEquals(0, config.scoreConfig.initialScore)
        assertEquals(listOf(1, 4, 8, 16), GuobiaoGameLength.entries.map { it.totalRounds })
    }

    /** 起和番數可以調低到 1，不能調高。 */
    @Test
    fun `the minimum fan can only be lowered`() {
        GuobiaoRuleConfig(minimumWinConstraint = 1)
        assertFailsWith<IllegalArgumentException> { GuobiaoRuleConfig(minimumWinConstraint = 0) }
        assertFailsWith<IllegalArgumentException> { GuobiaoRuleConfig(minimumWinConstraint = 9) }
    }
}
