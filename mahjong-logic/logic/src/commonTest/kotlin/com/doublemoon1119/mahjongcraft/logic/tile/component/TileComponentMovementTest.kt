package com.doublemoon1119.mahjongcraft.logic.tile.component

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.uuid.Uuid

/** 驗證同一張牌換區域時，身分與組件互不混淆。 */
class TileComponentMovementTest {
    /** 牌山摸入、整理及捨牌都保留原有組件，不依牌面種類共享。 */
    @Test
    fun `draw sort and discard preserve per tile components`() {
        val open = tile()
        val hidden = open.copy(id = Uuid.random(), components = ComponentSet.EMPTY)
        val wall = TileWall(listOf(open, hidden))
        val draw = wall.draw()
        assertEquals(open, draw.tile)
        val hand = Hand(lastDrawn = draw.tile)
        assertEquals(open, hand.standingTiles.single())
        val discarded = requireNotNull(hand.discardById(open.id))
        assertEquals(open, discarded.tile)
        assertEquals(hidden, draw.wall.draw().tile)
        assertNotEquals(open.components, hidden.components)
    }

    /** 建立帶有公開特性、但不因此改變牌面或姿態的獨立牌張。 */
    private fun tile(): IdentifiedTile = IdentifiedTile(
        id = Uuid.random(),
        tile = Tile.Numeric(Tile.Suit.Character, 1),
        components = ComponentSet.EMPTY.with(BuiltInTileComponents.FACE_ACCESS, TileFaceAccess.Public),
    )
}
