package com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import kotlin.jvm.JvmSynthetic

/**
 * 數牌固定使用的素材 key，格式為 `{花色字母}{數值}`。不需要 registry，可在登記期間使用。
 *
 * @return 對應的 Minecraft 素材 key。
 */
fun Tile.Numeric.standardAssetKey(): String = "${suit.assetPrefix}$value"

/**
 * 字牌固定使用的素材 key，例如 `east`、`white_dragon`。不需要 registry，可在登記期間使用。
 *
 * @return 對應的 Minecraft 素材 key。
 */
fun Tile.Honor.standardAssetKey(): String = when (this) {
    Tile.Honor.East -> "east"
    Tile.Honor.South -> "south"
    Tile.Honor.West -> "west"
    Tile.Honor.North -> "north"
    Tile.Honor.Red -> "red_dragon"
    Tile.Honor.Green -> "green_dragon"
    Tile.Honor.White -> "white_dragon"
}

/**
 * 數牌花色對應的單字母素材前綴。
 *
 * @return 萬、餅、條分別對應的素材前綴。
 */
@MahjongCraftPlatformApi
@get:JvmSynthetic
val Tile.Suit.assetPrefix: Char
    get() = when (this) {
        Tile.Suit.Character -> 'm'
        Tile.Suit.Dot -> 'p'
        Tile.Suit.Bamboo -> 's'
    }
