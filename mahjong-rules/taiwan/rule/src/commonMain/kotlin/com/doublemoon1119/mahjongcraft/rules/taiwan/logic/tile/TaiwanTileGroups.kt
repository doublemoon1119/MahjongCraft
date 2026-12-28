package com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanPlayerTileAreaIds

/** 可以組成牌型的 34 種一般牌，不含花牌。 */
internal val STANDARD_TILE_KINDS: List<Tile> = Tile.Suit.entries.flatMap { suit -> (1..9).map { Tile.Numeric(suit, it) } } +
    listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.North, Tile.Honor.White, Tile.Honor.Green, Tile.Honor.Red)

/** 這個風位的風牌。 */
internal val Wind.tile: Tile.Honor
    get() = when (this) {
        Wind.EAST -> Tile.Honor.East
        Wind.SOUTH -> Tile.Honor.South
        Wind.WEST -> Tile.Honor.West
        Wind.NORTH -> Tile.Honor.North
    }

/** 是否為槓，包含暗槓、明槓與加槓。 */
internal val Meld.isKan: Boolean get() = type == MeldType.OpenKan || type == MeldType.AddedKan || type == MeldType.ClosedKan

/** 玩家已公開的花牌，依公開順序排列。 */
internal val MahjongPlayer.flowers: List<IdentifiedTile> get() = tileAreas[TaiwanPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty()

/** 玩家已公開的花牌牌面，依公開順序排列。 */
internal val MahjongPlayerSnapshot.flowerFaces: List<Tile>
    get() = tileAreas.firstOrNull { it.id == TaiwanPlayerTileAreaIds.FLOWERS }?.tiles.orEmpty().mapNotNull { it.tile }
