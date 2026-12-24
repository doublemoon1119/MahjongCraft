package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.wall

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.table.TileComposition
import com.doublemoon1119.mahjongcraft.logic.table.TileCompositionEntry
import com.doublemoon1119.mahjongcraft.logic.table.TileWallFactory
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileFaces
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes

/**
 * 國標麻將的牌山：數牌與字牌各四張，使用花牌時另加八張不同的花牌。
 *
 * @property config 決定是否使用花牌的規則設定。
 */
class GuobiaoWallFactory(private val config: GuobiaoRuleConfig) : TileWallFactory {
    override fun composition(): TileComposition {
        val faces = GuobiaoTileFaces.ALL.map { TileCompositionEntry(TileValue(it), COPIES_PER_TILE) }
        val flowers = if (config.useFlowerTiles) GuobiaoTileTypes.ALL.map { TileCompositionEntry(TileValue(Tile.Extension(it)), 1) } else emptyList()
        return TileComposition(faces + flowers)
    }

    private companion object {
        /** 每種數牌與字牌的張數。 */
        const val COPIES_PER_TILE: Int = 4
    }
}
