package com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0

/** MahjongCraft 內建動作語音使用的穩定 ID。 */
object BuiltInGameActionSoundIds {
    /** 吃牌。 */
    const val CHI: String = "mahjongcraft:chi"

    /** 碰牌。 */
    const val PON: String = "mahjongcraft:pon"

    /** 所有種類的槓牌。 */
    const val KAN: String = "mahjongcraft:kan"

    /** 榮和。 */
    const val RON: String = "mahjongcraft:ron"

    /** 自摸。 */
    const val TSUMO: String = "mahjongcraft:tsumo"

    /**
     * 規則流程把玩家手中的牌移出再補回來，例如台灣麻將的補花。
     *
     * 牌譜把這種流程整輪記成一筆，沒有各自的動作；回放時以這個 ID 找出每位玩家移出牌時的語音。
     */
    const val TILE_REPLACEMENT: String = "mahjongcraft:tile_replacement"
}
