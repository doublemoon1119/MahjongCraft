package com.doublemoon1119.mahjongcraft.testing.logic.table

import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 用於單元測試的 [TableState] 工廠，不預設任何規則的桌況組件。
 *
 * 需要規則預設組件時，使用該規則測試輔助提供的工廠，例如日麻的 `FakeRiichiTableStateFactory`。
 */
object FakeTableStateFactory : TestTableStateFactory(defaultComponents = { ComponentSet.EMPTY })

/**
 * 測試用的打牌順序。
 *
 * - 各家依座位順序輪流：先排每家第一張，再排每家第二張，依此類推。
 * - 被鳴走的牌也列入。
 *
 * @param players 依座位順序排列的玩家。
 * @return 每張捨牌剛好出現一次的順序。
 */
fun interleavedDiscardOrder(players: List<MahjongPlayer>): List<Uuid> {
    val piles = players.map { player -> player.discardPile.entries.map { it.tile.id } }
    return (0 until (piles.maxOfOrNull { it.size } ?: 0)).flatMap { index -> piles.mapNotNull { it.getOrNull(index) } }
}
