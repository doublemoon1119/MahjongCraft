package com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.table.TileComposition
import com.doublemoon1119.mahjongcraft.logic.table.TileCompositionEntry
import com.doublemoon1119.mahjongcraft.logic.table.TileWallFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileValues

/**
 * 三人日本麻將的 108 張牌山：萬子只有一萬與九萬，筒子、條子與字牌照常各 4 張。
 *
 * 赤寶牌為 2 張時，五筒與五條各有一張赤牌。使用透明牌時，每種牌四張中三張帶透明牌組件。
 *
 * @property config 三人日本麻將的規則配置。
 */
class ThreePlayerRiichiWallFactory(private val config: ThreePlayerRiichiRuleConfig) : TileWallFactory {
    override fun composition(): TileComposition {
        val tiles = mutableListOf<TileValue>()
        val hasRedFives = config.redDoraCount == ThreePlayerRiichiRuleConfig.THREE_PLAYER_RED_DORA_COUNT

        Tile.Suit.entries.forEach { suit ->
            val values = if (suit == Tile.Suit.Character) listOf(1, 9) else (1..9).toList()
            values.forEach { value ->
                repeat(COPIES_PER_TILE) { count ->
                    val isRedFive = hasRedFives && suit != Tile.Suit.Character && value == 5 && count == 0
                    val tile = if (isRedFive) RiichiTileValues.redFive(suit) else TileValue(Tile.Numeric(suit, value))
                    tiles += RiichiTileValues.withTransparency(tile, count, config.transparentTiles)
                }
            }
        }
        HONORS.forEach { honor ->
            repeat(COPIES_PER_TILE) { count -> tiles += RiichiTileValues.withTransparency(TileValue(honor), count, config.transparentTiles) }
        }
        return TileComposition(tiles.groupingBy { it }.eachCount().map { (value, count) -> TileCompositionEntry(value, count) })
    }

    private companion object {
        /** 每種牌的張數。 */
        const val COPIES_PER_TILE = 4

        /** 風牌與三元牌。 */
        val HONORS = listOf(
            Tile.Honor.East,
            Tile.Honor.South,
            Tile.Honor.West,
            Tile.Honor.North,
            Tile.Honor.White,
            Tile.Honor.Green,
            Tile.Honor.Red,
        )
    }
}
