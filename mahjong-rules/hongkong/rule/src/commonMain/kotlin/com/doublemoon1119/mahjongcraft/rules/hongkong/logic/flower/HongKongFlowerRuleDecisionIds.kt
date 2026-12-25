package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 香港麻將補花與花糊流程的規則步驟 ID。 */
object HongKongFlowerRuleDecisionIds {
    /** 開局時各家依序補花。 */
    val PROCESS_OPENING_FLOWERS: String = MahjongCraftMetadata.id("hongkong/process_opening_flowers")

    /** 接續摸牌後的補花。 */
    val PROCESS_DRAWN_FLOWER: String = MahjongCraftMetadata.id("hongkong/process_drawn_flower")

    /** 有七張或八張花牌時，詢問是否花糊。 */
    val FLOWER_WIN: String = MahjongCraftMetadata.id("hongkong/flower_win")

    /** 放棄花糊並繼續補花的選項。 */
    val PASS_FLOWER_WIN: String = MahjongCraftMetadata.id("hongkong/pass_flower_win")
}
