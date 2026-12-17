package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile

/**
 * 依捨牌順序排列的牌河。
 *
 * @property entries 依捨牌順序排列的牌張與取走標記。
 */
internal data class MinimalTestDiscardPile(
    override val entries: List<DiscardPile.DiscardEntry> = emptyList(),
) : DiscardPile<DiscardPile.DiscardEntry> {
    override fun discard(entry: DiscardPile.DiscardEntry): MinimalTestDiscardPile = copy(entries = entries + entry)

    override fun discardTile(tile: IdentifiedTile): MinimalTestDiscardPile = discard(DiscardPile.DiscardEntry(tile))

    override fun takeLast(): MinimalTestDiscardPile {
        val last = entries.lastOrNull() ?: return this
        return copy(entries = entries.dropLast(1) + last.withTaken())
    }

    override fun replaceTile(tile: IdentifiedTile): MinimalTestDiscardPile {
        val replaced = entries.map { entry -> if (!entry.isTaken && entry.tile.id == tile.id) entry.withTile(tile) else entry }
        require(replaced.count { !it.isTaken && it.tile.id == tile.id } == 1) { "Tile is not in the current discard area" }
        return copy(entries = replaced)
    }

    override fun replaceEntryComponents(index: Int, components: ComponentSet): MinimalTestDiscardPile {
        require(index in entries.indices) { "Discard entry index is out of range" }
        return copy(entries = entries.mapIndexed { position, entry -> if (position == index) entry.withComponents(components) else entry })
    }
}
