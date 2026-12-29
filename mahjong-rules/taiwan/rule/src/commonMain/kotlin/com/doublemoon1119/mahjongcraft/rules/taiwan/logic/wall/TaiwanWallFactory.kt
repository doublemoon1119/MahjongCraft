package com.doublemoon1119.mahjongcraft.rules.taiwan.logic.wall

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.table.TileComposition
import com.doublemoon1119.mahjongcraft.logic.table.TileCompositionEntry
import com.doublemoon1119.mahjongcraft.logic.table.TileWallFactory
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes

/**
 * 台灣麻將牌山生成工廠。
 *
 * 負責生成具備唯一識別碼的台灣麻將牌。
 * 支援根據 [TaiwanRuleConfig] 的設定決定是否加入花牌。
 *
 * @property config 台灣麻將的規則配置。
 */
class TaiwanWallFactory(private val config: TaiwanRuleConfig) : TileWallFactory {

    /**
     * 取得台灣麻將牌組組成。
     *
     * 生成邏輯包含：
     * 1. 基礎數牌 (萬、筒、條) 各 36 張，固定無赤牌。
     * 2. 字牌 (東南西北、中發白) 各 4 張，總計 28 張。
     * 3. 根據配置 [TaiwanRuleConfig.useFlowerTiles] 決定是否加入 8 張花牌 (春夏秋冬、梅蘭竹菊)。
     *
     * @return 包含 136 或 144 張牌值的組成，不產生牌張身分。
     */
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    override fun composition(): TileComposition {
        val tiles = mutableListOf<TileValue>()

        // 1. 生成基礎數牌 (無赤牌)
        Tile.Suit.entries.forEach { suit ->
            for (value in 1..9) {
                repeat(4) {
                    val tile = Tile.Numeric(suit, value)
                    tiles.add(TileValue(tile))
                }
            }
        }

        // 2. 生成字牌
        val honors = listOf(
            Tile.Honor.East,
            Tile.Honor.South,
            Tile.Honor.West,
            Tile.Honor.North,
            Tile.Honor.Red,
            Tile.Honor.Green,
            Tile.Honor.White,
        )
        honors.forEach { honor ->
            repeat(4) {
                tiles.add(TileValue(honor))
            }
        }

        // 3. 根據配置決定是否加入花牌
        if (config.useFlowerTiles) {
            TaiwanTileTypes.createAll().forEach { flower ->
                tiles.add(TileValue(flower))
            }
        }

        return TileComposition(tiles.groupingBy { it }.eachCount().map { (value, count) -> TileCompositionEntry(value, count) })
    }
}
