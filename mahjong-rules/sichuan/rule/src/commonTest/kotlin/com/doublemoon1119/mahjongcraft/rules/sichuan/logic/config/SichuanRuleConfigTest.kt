package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證四川麻將規則設定的預設值與範圍。 */
class SichuanRuleConfigTest {
    /** 預設為換三張、血戰到底、定缺、承認七對，四人各 13 張，沒有保留區。 */
    @Test
    fun `defaults follow the decided house rules`() {
        val config = SichuanRuleConfig()

        assertTrue(config.exchangeThree)
        assertEquals(SichuanAfterWin.BLOOD_BATTLE, config.afterWin)
        assertTrue(config.voidSuit)
        assertTrue(config.sevenPairs)
        assertFalse(config.heavenlyAndEarthlyWins)
        assertEquals(13, config.initialHandSize)
        assertEquals(0, config.reservedTileCount)
        assertEquals(1, config.scoreConfig.baseScore)
        assertEquals(3, config.scoreConfig.fanCap)
        assertEquals(SichuanSelfDrawBonus.ADD_BASE, config.scoreConfig.selfDrawBonus)
    }

    /** 底分要大於 0，局數要大於 0。 */
    @Test
    fun `invalid scores and lengths are rejected`() {
        assertFailsWith<IllegalArgumentException> { SichuanScoreConfig(baseScore = 0) }
        assertFailsWith<IllegalArgumentException> { SichuanGameLength(totalRounds = 0) }
    }

    /** 最低番數可以等於封頂番數，超過時拒絕。 */
    @Test
    fun `the minimum fan must not exceed the fan cap`() {
        assertEquals(3, SichuanRuleConfig(minimumWinConstraint = 3, scoreConfig = SichuanScoreConfig(fanCap = 3)).minimumWinConstraint)
        assertFailsWith<IllegalArgumentException> { SichuanRuleConfig(minimumWinConstraint = 4, scoreConfig = SichuanScoreConfig(fanCap = 3)) }
    }
}
