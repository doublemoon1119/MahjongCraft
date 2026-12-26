package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.wall

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.table.TileComposition
import com.doublemoon1119.mahjongcraft.logic.table.TileCompositionEntry
import com.doublemoon1119.mahjongcraft.logic.table.TileWallFactory
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileFaces
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes

/**
 * 香港麻將的牌山：數牌與字牌各四張，使用花牌時另加八張不同的花牌。
 *
 * @property config 決定是否使用花牌的規則設定。
 */
class HongKongWallFactory(private val config: HongKongRuleConfig) : TileWallFactory {
    override fun composition(): TileComposition {
        val faces = HongKongTileFaces.ALL.map { TileCompositionEntry(TileValue(it), COPIES_PER_TILE) }
        val flowers = if (config.useFlowerTiles) HongKongTileTypes.ALL.map { TileCompositionEntry(TileValue(Tile.Extension(it)), 1) } else emptyList()
        return TileComposition(faces + flowers)
    }

    private companion object {
        /** 每種數牌與字牌的張數。 */
        const val COPIES_PER_TILE: Int = 4
    }
}
