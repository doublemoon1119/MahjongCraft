package com.doublemoon1119.mahjongcraft.ai.api.expectation.v0

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** 驗證聽牌型放銃估計建立時的牌張數量檢查。 */
class WaitShapeDangerTest {
    /** 每種牌至少要有兩張，才能估計雙碰與單騎。 */
    @Test
    fun `fewer than two copies per tile kind is rejected`() {
        val tileKinds = listOf(Tile.Numeric(Tile.Suit.Character, 1))

        WaitShapeDanger(tileKinds = tileKinds, copiesPerTile = 2)
        assertFailsWith<IllegalArgumentException> {
            WaitShapeDanger(tileKinds = tileKinds, copiesPerTile = 1)
        }
    }
}
