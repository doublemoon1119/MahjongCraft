package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
/**
 * 玩家摸一張牌的結果。
 *
 * @property tableState 摸牌後的桌況。
 * @property tile 摸到的牌。
 */
data class PlayerDraw(
    val tableState: TableState,
    val tile: IdentifiedTile,
)
