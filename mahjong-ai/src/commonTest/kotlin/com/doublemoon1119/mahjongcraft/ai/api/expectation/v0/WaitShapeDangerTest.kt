package com.doublemoon1119.mahjongcraft.ai.api.expectation.v0

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreas
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證聽牌型放銃估計的牌張數量檢查與可見牌計數。 */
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

    /** 牌從牌河移到贏家面前後仍看得到，危險度與它留在牌河時相同。 */
    @Test
    fun `a discard moved in front of a player still counts as seen`() {
        val tile = Tile.Numeric(Tile.Suit.Character, 1)
        val identified = FakeIdentifiedTileFactory.create(tile)
        val self = FakeMahjongPlayerFactory.create(Wind.SOUTH)
        val river = FakeDiscardPile().discardTile(identified)
        val inRiver = FakeMahjongPlayerFactory.create(Wind.EAST, discardPile = river)
        val setAside = inRiver.copy(discardPile = river.takeLast(), tileAreas = PlayerTileAreas.EMPTY.withArea("test:won_tiles", listOf(identified)))
        val danger = WaitShapeDanger(tileKinds = listOf(tile), copiesPerTile = 4)

        val (before, after) = listOf(inRiver, setAside).map { opponent ->
            val snapshot = FakeTableStateFactory.create(players = listOf(opponent, self)).toSnapshot(setOf(self.id))
            danger.estimate(view = PositionView(snapshot = snapshot, evaluatorId = self.id), tile = tile, unwinnableTiles = emptySet())
        }

        assertEquals(before, after)
    }
}
