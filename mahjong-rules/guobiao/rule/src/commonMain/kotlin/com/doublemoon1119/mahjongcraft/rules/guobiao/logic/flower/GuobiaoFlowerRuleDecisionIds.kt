package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 國標麻將補花流程的規則步驟 ID。 */
object GuobiaoFlowerRuleDecisionIds {
    /** 開局時各家依序補花。 */
    val PROCESS_OPENING_FLOWERS: String = MahjongCraftMetadata.id("guobiao/process_opening_flowers")

    /** 玩家可以不補花時，開局詢問一位持有花牌的玩家。 */
    val CHOOSE_OPENING_FLOWERS: String = MahjongCraftMetadata.id("guobiao/choose_opening_flowers")

    /** 開局有兩張以上的花牌時，全部補掉的選項。只有一張時使用補花動作的識別碼。 */
    val REPLACE_ALL_FLOWERS: String = MahjongCraftMetadata.id("guobiao/replace_all_flowers")

    /** 開局有兩張以上的花牌時，只補一張的選項。 */
    val REPLACE_ONE_FLOWER: String = MahjongCraftMetadata.id("guobiao/replace_one_flower")

    /** 開局把花牌留在手上的選項。 */
    val KEEP_FLOWERS: String = MahjongCraftMetadata.id("guobiao/keep_flowers")

    /** 接續摸牌後的補花。 */
    val PROCESS_DRAWN_FLOWER: String = MahjongCraftMetadata.id("guobiao/process_drawn_flower")
}
