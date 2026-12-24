package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 國標麻將補花流程的規則步驟 ID。 */
object GuobiaoFlowerRuleDecisionIds {
    /** 開局時各家依序補花。 */
    val PROCESS_OPENING_FLOWERS: String = MahjongCraftMetadata.id("guobiao/process_opening_flowers")

    /** 接續摸牌後的補花。 */
    val PROCESS_DRAWN_FLOWER: String = MahjongCraftMetadata.id("guobiao/process_drawn_flower")
}
