package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

/** 結算面板使用的聲音 ID。預設引用原版的聲音，資源包可以單獨替換。 */
object SettlementSounds {
    /** 胡牌與流局結算的面板逐項顯示內容時的聲音。 */
    const val DETAIL_REVEAL: String = "mahjongcraft:settlement.detail_reveal"

    /** 分數排行的名次確定時的聲音。 */
    const val RANKING_SETTLED: String = "mahjongcraft:settlement.ranking_settled"

    /** 終局面板揭曉一般名次時的聲音。 */
    const val MATCH_ROW_REVEAL: String = "mahjongcraft:match_settlement.row_reveal"

    /** 終局面板揭曉第一名時的聲音。 */
    const val MATCH_CHAMPION_REVEAL: String = "mahjongcraft:match_settlement.champion_reveal"

    /** 全部聲音事件的完整 ID。 */
    val ALL: List<String> = listOf(DETAIL_REVEAL, RANKING_SETTLED, MATCH_ROW_REVEAL, MATCH_CHAMPION_REVEAL)
}
