package com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.group

import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.util.isHonor
import com.doublemoon1119.mahjongcraft.logic.util.isTerminal

/** 這個風位的風牌。 */
internal val Wind.tile: Tile.Honor
    get() = when (this) {
        Wind.EAST -> Tile.Honor.East
        Wind.SOUTH -> Tile.Honor.South
        Wind.WEST -> Tile.Honor.West
        Wind.NORTH -> Tile.Honor.North
    }

/** 是否為么九牌：一、九的數牌或字牌。 */
internal val Tile.isTerminalOrHonor: Boolean get() = isTerminal || isHonor

/** 是否為槓，包含暗槓、明槓與加槓。 */
internal val Meld.isKan: Boolean get() = type == MeldType.OpenKan || type == MeldType.AddedKan || type == MeldType.ClosedKan
