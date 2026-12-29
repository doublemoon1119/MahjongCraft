package com.doublemoon1119.mahjongcraft.logic.util

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind

/**
 * 檢查是否為老頭牌（1 或 9 的數牌）。
 */
val Tile.isTerminal: Boolean
    get() = (this as? Tile.Numeric)?.let { it.value == 1 || it.value == 9 } ?: false

/**
 * 檢查是否為字牌。
 */
val Tile.isHonor: Boolean
    get() = this is Tile.Honor

/**
 * 檢查是否為風牌（東南西北，不含三元牌）。
 */
val Tile.isWind: Boolean
    get() = this is Tile.Honor && this in setOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.North)

/**
 * 取得牌的花色，若為數牌則返回花色，否則返回 null。
 */
val Tile.suit: Tile.Suit?
    get() = (this as? Tile.Numeric)?.suit

/**
 * 這個方位的風牌，用於判斷場風與自風。
 */
val Wind.tile: Tile.Honor
    get() = when (this) {
        Wind.EAST -> Tile.Honor.East
        Wind.SOUTH -> Tile.Honor.South
        Wind.WEST -> Tile.Honor.West
        Wind.NORTH -> Tile.Honor.North
    }

/**
 * 是否為槓，包含明槓、暗槓與加槓。
 */
val MeldType.isKan: Boolean
    get() = this == MeldType.OpenKan || this == MeldType.ClosedKan || this == MeldType.AddedKan
