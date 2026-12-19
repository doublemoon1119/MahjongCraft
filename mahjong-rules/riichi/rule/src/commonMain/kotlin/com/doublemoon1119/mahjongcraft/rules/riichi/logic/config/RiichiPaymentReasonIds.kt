package com.doublemoon1119.mahjongcraft.rules.riichi.logic.config

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 日本立直麻將（含三人）的收付原因識別碼。 */
object RiichiPaymentReasonIds {
    /** 宣告立直時放進供託的一支立直棒。 */
    val RIICHI_STICK: String = MahjongCraftMetadata.id("riichi/riichi_stick_payment")

    /** 和牌者收下的供託。 */
    val DEPOSITS: String = MahjongCraftMetadata.id("riichi/deposits_payment")

    /** 放銃：打出被別人榮和的牌的玩家付出的和牌點數。 */
    val DEAL_IN: String = MahjongCraftMetadata.id("riichi/deal_in_payment")

    /** 和牌時的本場點數。 */
    val HONBA: String = MahjongCraftMetadata.id("riichi/honba_payment")
}
