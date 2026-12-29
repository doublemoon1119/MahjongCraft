package com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.group

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.util.isHonor
import com.doublemoon1119.mahjongcraft.logic.util.isTerminal

/** 是否為么九牌：一、九的數牌或字牌。 */
internal val Tile.isTerminalOrHonor: Boolean get() = isTerminal || isHonor
