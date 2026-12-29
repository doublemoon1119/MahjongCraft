package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 四川麻將牌河的標記與替換。 */
@Suppress("DEPRECATION") // 棄用期間仍要維持原本的行為。
class SichuanDiscardPileTest {
    /** 取走最後一張只留下標記；空的牌河沒有可取的牌，保持不變。 */
    @Test
    fun `taking the last tile marks it and leaves an empty pile alone`() {
        val pile = (1..2).fold(SichuanDiscardPile()) { pile, value -> pile.discardTile(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, value))) }

        assertEquals(listOf(false, true), pile.takeLast().entries.map { it.isTaken })
        assertEquals(SichuanDiscardPile(), SichuanDiscardPile().takeLast())
    }

    /** 更新牌的附加資料時只更新仍在牌河的那張；已被取走或不在牌河的牌不能更新。 */
    @Test
    fun `only a tile still in the pile can be updated`() {
        val stays = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val taken = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 2))
        val pile = SichuanDiscardPile().discardTile(stays).discardTile(taken).takeLast()
        val marker = ComponentType(id = "test:marker", valueClass = String::class, copyValue = { it }, target = BuiltInComponentOwners.TILE)
        val replacement = stays.copy(components = ComponentSet.EMPTY.with(marker, "marked"))

        assertEquals(listOf(replacement, taken), pile.replaceTile(replacement).entries.map { it.tile })
        assertFailsWith<IllegalArgumentException> { pile.replaceTile(taken) }
        assertFailsWith<IllegalArgumentException> { pile.replaceTile(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 3))) }
    }

    /** 替換一筆捨牌紀錄的附加資料時，其他紀錄不變；超出範圍的位置會被拒絕。 */
    @Test
    fun `replacing entry components leaves the other entries alone`() {
        val marker = ComponentType(id = "test:marker", valueClass = String::class, copyValue = { it }, target = BuiltInComponentOwners.DISCARD_ENTRY)
        val pile = (1..2).fold(SichuanDiscardPile()) { pile, value -> pile.discardTile(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, value))) }

        val updated = pile.replaceEntryComponents(index = 1, components = ComponentSet.EMPTY.with(marker, "marked"))

        assertEquals(listOf(null, "marked"), updated.entries.map { it.components[marker] })
        assertEquals(pile.entries.map { it.tile }, updated.entries.map { it.tile })
        assertFailsWith<IllegalArgumentException> { pile.replaceEntryComponents(index = 2, components = ComponentSet.EMPTY) }
    }
}
