package com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.component.ComponentType
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * 針對 [TaiwanDiscardPile] 及其基礎行為進行單元測試。
 *
 * [TaiwanDiscardPile] 為不可變值物件，`discard()`/`takeLast()` 皆回傳新的實例，
 * 因此測試以 `pile = pile.xxx(...)` 的重新賦值方式驗證各項操作。
 */
@Suppress("DEPRECATION") // 棄用期間仍要維持原本的行為。
class TaiwanDiscardPileTest {

    /**
     * 驗證台灣麻將牌河的基礎存儲功能。
     */
    @Test
    fun `test taiwan discard pile basic storage`() {
        var pile = TaiwanDiscardPile()
        val tile = FakeIdentifiedTileFactory.create(Tile.Honor.East)

        // 台灣麻將僅使用基礎的 DiscardEntry
        val entry = DiscardPile.DiscardEntry(tile)
        pile = pile.discard(entry)

        assertEquals(1, pile.entries.size)
        assertEquals(tile, pile.entries.first().tile)
    }

    /**
     * 驗證台灣麻將的鳴牌標記功能。
     */
    @Test
    fun `test taiwan takeLast behavior`() {
        var pile = TaiwanDiscardPile()
        val tile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9))

        pile = pile.discard(DiscardPile.DiscardEntry(tile))

        // 模擬被碰走
        pile = pile.takeLast()

        assertTrue(pile.entries.first().isTaken)
    }

    /**
     * 驗證在牌河為空時執行 takeLast 不應拋出異常。
     */
    @Test
    fun `test takeLast on empty taiwan pile`() {
        val pile = TaiwanDiscardPile()
        // 應安全執行
        val updatedPile = pile.takeLast()
        assertEquals(0, updatedPile.entries.size)
    }

    /** 更新牌的附加資料時只更新仍在牌河的那張；已被取走或不在牌河的牌不能更新。 */
    @Test
    fun `only a tile still in the pile can be updated`() {
        val stays = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val taken = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 2))
        val pile = TaiwanDiscardPile().discardTile(stays).discardTile(taken).takeLast()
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
        val pile = (1..2).fold(TaiwanDiscardPile()) { pile, value -> pile.discardTile(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, value))) }

        val updated = pile.replaceEntryComponents(index = 1, components = ComponentSet.EMPTY.with(marker, "marked"))

        assertEquals(listOf(null, "marked"), updated.entries.map { it.components[marker] })
        assertEquals(pile.entries.map { it.tile }, updated.entries.map { it.tile })
        assertFailsWith<IllegalArgumentException> { pile.replaceEntryComponents(index = 2, components = ComponentSet.EMPTY) }
    }
}
