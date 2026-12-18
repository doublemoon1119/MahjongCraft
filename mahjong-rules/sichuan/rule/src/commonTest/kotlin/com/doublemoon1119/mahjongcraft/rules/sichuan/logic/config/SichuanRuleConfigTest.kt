package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證四川麻將規則設定的預設值與棄三張鎖住的欄位。 */
class SichuanRuleConfigTest {
    /** 預設為換三張、血戰到底、定缺、承認七對，四人各 13 張，沒有保留區。 */
    @Test
    fun `defaults follow the decided house rules`() {
        val config = SichuanRuleConfig()

        assertEquals(SichuanVariant.THREE_TILE_EXCHANGE, config.variant)
        assertEquals(SichuanAfterWin.BLOOD_BATTLE, config.afterWin)
        assertTrue(config.voidSuitRequired)
        assertTrue(config.sevenPairsAllowed)
        assertFalse(config.heavenlyAndEarthlyWins)
        assertEquals(13, config.initialHandSize)
        assertEquals(0, config.reservedTileCount)
        assertEquals(4, config.targetMelds)
        assertEquals(1, config.scoreConfig.baseScore)
        assertEquals(3, config.scoreConfig.fanCap)
        assertEquals(SichuanSelfDrawBonus.ADD_BASE, config.scoreConfig.selfDrawBonus)
    }

    /** 棄三張後手上只剩 10 張：要三組面子、不能做七對、一定要定缺，不看另外兩個設定。 */
    @Test
    fun `discarding three needs three sets and locks seven pairs and the void suit`() {
        val config = SichuanRuleConfig(variant = SichuanVariant.DISCARD_THREE, voidSuit = false, sevenPairs = true)

        assertEquals(3, config.targetMelds)
        assertFalse(config.sevenPairsAllowed)
        assertTrue(config.voidSuitRequired)
    }

    /** 不換三張時照設定決定是否定缺。 */
    @Test
    fun `no exchange keeps the void suit setting`() {
        assertFalse(SichuanRuleConfig(variant = SichuanVariant.NO_EXCHANGE, voidSuit = false).voidSuitRequired)
    }

    /** 底分要大於 0，局數要大於 0。 */
    @Test
    fun `invalid scores and lengths are rejected`() {
        assertFailsWith<IllegalArgumentException> { SichuanScoreConfig(baseScore = 0) }
        assertFailsWith<IllegalArgumentException> { SichuanGameLength(totalRounds = 0) }
    }
}
