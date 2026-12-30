package com.doublemoon1119.mahjongcraft.rules.taiwan.flow

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItemsDefinition
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsWin
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsWinPatterns
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds

/** 台灣麻將的玩家統計項目。 */
object TaiwanStatisticsItems {
    /** 平均台數：每次和牌的合計台數。閒家自摸時不含只有莊家多付的台數。 */
    val WIN_TAI: String = MahjongCraftMetadata.id("taiwan/statistics/win_tai")

    /** 登記定義：以合計台數比較和牌的大小；莊家與連莊的台數不是牌型，不列入台型的次數。 */
    internal val DEFINITION: PlayerStatisticsItemsDefinition = PlayerStatisticsItemsDefinition(
        ruleModuleId = TaiwanRuleModuleIds.TAIWAN,
        items = listOf(PlayerStatisticsItem.WinAverage(WIN_TAI, ::totalTai)),
        winPatterns = StatisticsWinPatterns(
            detailFieldId = TaiwanWinSettlementIds.TAI_FIELD,
            excludedEntryIds = setOf(TaiwanWinSettlementIds.DEALER_ENTRY, TaiwanWinSettlementIds.DEALER_STREAK_ENTRY),
        ),
        winSize = { win -> totalTai(win) ?: win.points },
    )

    /** 取得和牌的合計台數。詳情沒有合計台數時為 null。 */
    private fun totalTai(win: StatisticsWin): Int? = win.quantity(TaiwanWinSettlementIds.TAI_TOTAL_FIELD, TaiwanWinSettlementIds.TAI_UNIT)
}
