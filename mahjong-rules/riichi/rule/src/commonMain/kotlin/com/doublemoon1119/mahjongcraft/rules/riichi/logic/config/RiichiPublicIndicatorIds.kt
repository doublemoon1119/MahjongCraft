package com.doublemoon1119.mahjongcraft.rules.riichi.logic.config

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 日本立直麻將（含三人）的公開標示識別碼。 */
object RiichiPublicIndicatorIds {
    /** 玩家已公開宣告立直。 */
    val RIICHI: String = MahjongCraftMetadata.id("riichi/riichi_indicator")

    /** 莊家的本場數，標在莊家身上。 */
    val HONBA: String = MahjongCraftMetadata.id("riichi/honba_indicator")

    /** 從前幾局留下、還沒有人收下的供託支數，標在莊家身上。 */
    val CARRIED_DEPOSITS: String = MahjongCraftMetadata.id("riichi/carried_deposits_indicator")
}
