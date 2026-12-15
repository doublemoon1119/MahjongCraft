package com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure

import com.doublemoon1119.mahjongcraft.logic.base.Tile

/**
 * 雀頭（RiichiJanto / 對子）。
 *
 * @property tile 構成雀頭的牌（去除赤寶牌標記後的代表牌）。
 */
data class RiichiJanto(val tile: Tile)
