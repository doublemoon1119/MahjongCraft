package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 四川麻將公開的玩家狀態與選項識別碼。 */
object SichuanPublicIndicatorIds {
    /** 定缺的花色，選項為 [voidSuitOption]。 */
    val VOID_SUIT: String = MahjongCraftMetadata.id("sichuan/void_suit")

    /**
     * 定缺花色的選項識別碼，同時用於定缺的選擇與公開狀態。
     *
     * @param suit 花色。
     * @return 選項識別碼。
     */
    fun voidSuitOption(suit: Tile.Suit): String = MahjongCraftMetadata.id("sichuan/void_suit/${suit.name.lowercase()}")

    /**
     * 由選項識別碼找回花色。
     *
     * @param optionId 選項識別碼。
     * @return 花色。不是定缺選項時為 null。
     */
    fun suitOf(optionId: String): Tile.Suit? = Tile.Suit.entries.firstOrNull { voidSuitOption(it) == optionId }
}
