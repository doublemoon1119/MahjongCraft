package com.doublemoon1119.mahjongcraft.rules.riichi.logic.config

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 內建日本麻將規則模組的穩定識別碼。 */
object RiichiRuleModuleIds {
    /** 四人日本麻將規則模組。 */
    val RIICHI: String = MahjongCraftMetadata.id("riichi")

    /** 三人日本麻將規則模組。 */
    val THREE_PLAYER: String = MahjongCraftMetadata.id("riichi_three_player")
}
