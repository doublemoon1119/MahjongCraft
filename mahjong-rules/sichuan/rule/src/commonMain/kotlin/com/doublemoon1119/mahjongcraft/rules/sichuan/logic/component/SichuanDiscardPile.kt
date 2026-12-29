package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.compatibility.RemoveIn
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile.DiscardEntry

/**
 * 四川麻將的牌河。
 *
 * 使用基礎的 [DiscardEntry] 作為紀錄型別，不包含立直等特殊狀態。
 *
 * 本類別為不可變值物件：[discard]、[takeLast] 皆不修改原實例，而是回傳新的 [SichuanDiscardPile] 實例。
 */
@Deprecated("Use PlainDiscardPile.", ReplaceWith("PlainDiscardPile", "com.doublemoon1119.mahjongcraft.logic.table.PlainDiscardPile"))
@RemoveIn("0.5.0", "Use PlainDiscardPile in the rule and read the discard piles of older saves and replays.")
@Suppress("DEPRECATION")
data class SichuanDiscardPile(
    private val _entries: List<DiscardPile.DiscardEntry> = emptyList(),
) : DiscardPile<DiscardPile.DiscardEntry> {

    /**
     * 獲取目前牌河中所有的四川麻將捨牌紀錄。
     */
    override val entries: List<DiscardPile.DiscardEntry> get() = _entries

    /**
     * 向牌河添加一項基礎捨牌紀錄。
     *
     * @param entry 基礎捨牌紀錄實體。
     * @return 加入該紀錄後的新 [SichuanDiscardPile] 實例。
     */
    override fun discard(entry: DiscardPile.DiscardEntry): SichuanDiscardPile = copy(_entries = _entries + entry)

    /**
     * 建立一筆基礎捨牌紀錄，並加入牌河。
     *
     * @param tile 欲捨棄的牌。
     * @return 加入該紀錄後的新 [SichuanDiscardPile] 實例。
     */
    override fun discardTile(tile: IdentifiedTile): SichuanDiscardPile = discard(DiscardEntry(tile))

    /**
     * 標記最後一項紀錄已被取走。
     *
     * @return 標記後的新 [SichuanDiscardPile] 實例。若牌河為空則回傳原實例。
     */
    override fun takeLast(): SichuanDiscardPile {
        val last = _entries.lastOrNull() ?: return this
        return copy(_entries = _entries.dropLast(1) + last.withTaken())
    }

    /** 替換目前仍在牌河的同張牌，不修改被取走的歷史紀錄。 */
    override fun replaceTile(tile: IdentifiedTile): SichuanDiscardPile {
        val entries = _entries.map { entry ->
            if (!entry.isTaken && entry.tile.id == tile.id) entry.withTile(tile) else entry
        }
        require(entries.count { !it.isTaken && it.tile.id == tile.id } == 1) { "Tile is not in the current discard area" }
        return copy(_entries = entries)
    }

    /** 替換指定紀錄的組件，其他紀錄保持原值。 */
    override fun replaceEntryComponents(index: Int, components: ComponentSet): SichuanDiscardPile {
        require(index in _entries.indices) { "Discard entry index is out of range" }
        return copy(_entries = _entries.mapIndexed { position, entry -> if (position == index) entry.withComponents(components) else entry })
    }
}
