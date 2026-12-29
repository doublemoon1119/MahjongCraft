package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet

/**
 * 只依序記住捨牌的一般牌河，給捨牌沒有額外狀態的規則使用。存檔格式由 MahjongCraft 登記，規則不必自行登記。
 *
 * 捨牌需要記住其他資料（例如日麻的立直宣告）時，由規則提供自己的 [DiscardPile]。
 *
 * @property entries 依捨牌順序排列的捨牌紀錄。
 */
data class PlainDiscardPile(
    override val entries: List<DiscardPile.DiscardEntry> = emptyList(),
) : DiscardPile<DiscardPile.DiscardEntry> {
    /**
     * 向牌河添加一項基礎捨牌紀錄。
     *
     * @param entry 基礎捨牌紀錄實體。
     * @return 加入該紀錄後的新 [PlainDiscardPile] 實例。
     */
    override fun discard(entry: DiscardPile.DiscardEntry): PlainDiscardPile = copy(entries = entries + entry)

    /**
     * 建立一筆基礎捨牌紀錄，並加入牌河。
     *
     * @param tile 欲捨棄的牌。
     * @return 加入該紀錄後的新 [PlainDiscardPile] 實例。
     */
    override fun discardTile(tile: IdentifiedTile): PlainDiscardPile = discard(DiscardPile.DiscardEntry(tile))

    /**
     * 標記最後一項紀錄已被取走。
     *
     * @return 標記後的新 [PlainDiscardPile] 實例。若牌河為空則回傳原實例。
     */
    override fun takeLast(): PlainDiscardPile {
        val last = entries.lastOrNull() ?: return this
        return copy(entries = entries.dropLast(1) + last.withTaken())
    }

    /** 替換目前仍在牌河的同張牌，不修改被取走的歷史紀錄。 */
    override fun replaceTile(tile: IdentifiedTile): PlainDiscardPile {
        val replaced = entries.map { entry ->
            if (!entry.isTaken && entry.tile.id == tile.id) entry.withTile(tile) else entry
        }
        require(replaced.count { !it.isTaken && it.tile.id == tile.id } == 1) { "Tile is not in the current discard area" }
        return copy(entries = replaced)
    }

    /** 替換指定紀錄的組件，其他紀錄保持原值。 */
    override fun replaceEntryComponents(index: Int, components: ComponentSet): PlainDiscardPile {
        require(index in entries.indices) { "Discard entry index is out of range" }
        return copy(entries = entries.mapIndexed { position, entry -> if (position == index) entry.withComponents(components) else entry })
    }
}
