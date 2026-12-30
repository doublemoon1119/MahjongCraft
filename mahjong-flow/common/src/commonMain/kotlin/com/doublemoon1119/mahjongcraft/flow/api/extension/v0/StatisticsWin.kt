package com.doublemoon1119.mahjongcraft.flow.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinDetailField
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.WinMethod
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason

/**
 * 玩家的一次和牌，用來計算 [PlayerStatisticsItem.WinAverage]。規則的特殊結果（例如日麻的流局滿貫）不算和牌。
 *
 * @property outcomeId 和牌結算原因識別碼。
 * @property method 和牌方式。規則直接成立的和牌（例如台灣麻將的八仙過海）為 [WinMethod.UNKNOWN]。
 * @property turn 和牌時的巡數，從 1 開始：玩家這一局已經打出的牌數，自摸時包含和牌的這一巡。
 * @property scoreChange 玩家在這次結算的分數增減。
 * @property paymentReasons 玩家在這次結算因各原因收付的分數。只有和牌一項時為空清單，此時以 [scoreChange] 為準。
 * @property detailFields 規則的和牌詳情中的條目與數值，不含牌面。
 */
class StatisticsWin(
    val outcomeId: String,
    val method: WinMethod,
    val turn: Int,
    val scoreChange: Int,
    val paymentReasons: List<SettlementPaymentReason>,
    val detailFields: List<WinDetailField>,
)
