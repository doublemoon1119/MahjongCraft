package com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanPlayerTileAreaIds

/** 玩家已公開的花牌，依公開順序排列。 */
internal val MahjongPlayer.flowers: List<IdentifiedTile> get() = tileAreas[TaiwanPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty()

/** 玩家已公開的花牌牌面，依公開順序排列。 */
internal val MahjongPlayerSnapshot.flowerFaces: List<Tile>
    get() = tileAreas.firstOrNull { it.id == TaiwanPlayerTileAreaIds.FLOWERS }?.tiles.orEmpty().mapNotNull { it.tile }
