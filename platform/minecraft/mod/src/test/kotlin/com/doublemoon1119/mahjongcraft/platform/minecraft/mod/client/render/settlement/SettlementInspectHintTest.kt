package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證結算排行面板什麼時候有查看明細的提示。 */
class SettlementInspectHintTest {
    /** 只有贏家有明細時，明細一直顯示著，不需要提示。 */
    @Test
    fun `offers no hint when a single player has details`() {
        assertFalse(SettlementInspectHint.isOffered(listOf(2, 0, 0, 0)))
    }

    /** 沒有人有明細時沒有東西可以查看。 */
    @Test
    fun `offers no hint without details`() {
        assertFalse(SettlementInspectHint.isOffered(listOf(0, 0, 0, 0)))
        assertFalse(SettlementInspectHint.isOffered(emptyList()))
    }

    /** 兩位以上玩家有明細時可以挑選要看誰。 */
    @Test
    fun `offers the hint when two players have details`() {
        assertTrue(SettlementInspectHint.isOffered(listOf(2, 0, 1, 0)))
    }
}
