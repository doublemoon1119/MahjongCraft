package com.doublemoon1119.mahjongcraft.rules.taiwan.flow

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 台灣麻將的玩家統計項目。 */
object TaiwanStatisticsItems {
    /** 平均台數：每次和牌的合計台數。閒家自摸時不含只有莊家多付的台數。 */
    val WIN_TAI: String = MahjongCraftMetadata.id("taiwan/statistics/win_tai")

    /** 依顯示順序排列的項目。 */
    internal val ALL: List<PlayerStatisticsItem> = listOf(
        element = PlayerStatisticsItem.WinAverage(WIN_TAI) { win ->
            win.detailFields.firstOrNull { it.id == TaiwanWinSettlementIds.TAI_TOTAL_FIELD }
                ?.quantities?.firstOrNull { it.unitId == TaiwanWinSettlementIds.TAI_UNIT }?.amount
        },
    )
}
