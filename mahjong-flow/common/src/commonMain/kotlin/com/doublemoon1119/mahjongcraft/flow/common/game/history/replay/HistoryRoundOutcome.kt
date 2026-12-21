package com.doublemoon1119.mahjongcraft.flow.common.game.history.replay

import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason

/**
 * 歷史局結算結果。
 *
 * @property reasonId 結算原因識別碼。
 * @property beneficiarySeats 保存的受益玩家座位，不假設結果必為和牌。
 * @property scoresBySeat 依座位索引排列的分數。
 * @property classification 保存的局結算分類。整場完成事實不含此資料。
 * @property responsibleSeats 保存的責任玩家座位。整場完成事實不含此資料。
 * @property transitionDirective 保存的下一任莊家。整場完成事實不含此資料。
 * @property scoreChangesBySeat 該次結算相對於交易前的分數變化。讀取器依交易前後分數補上，補上前為空。
 * @property winnerDetails 各贏家保存的規則專屬詳情。沒有胡牌詳情的結算（例如流局）為空。
 * @property earlierWinnerSeats 局完成摘要之前，同局各次胡牌結算的贏家座位。讀取器在局完成摘要補上，其他結算為空。
 * @property winningTile 胡牌結算的和牌張，不論是否攤牌。其他結算或沒有和牌張時為 null。
 * @property settlementStatusIdsBySeat 規則自訂的玩家結算狀態，依座位索引。沒有時為空。
 * @property paymentReasonsBySeat 各玩家因各原因收付的分數，依座位索引，原因依規則的結算順序排列。沒有時為空。
 * @property roundTotal 整局合計事實的每位玩家，依座位順序排列。其他結算為空。
 */
data class HistoryRoundOutcome(
    val reasonId: String,
    val beneficiarySeats: List<Int>,
    val scoresBySeat: Map<Int, Int>,
    val classification: RoundCompletionClassification? = null,
    val responsibleSeats: List<Int> = emptyList(),
    val transitionDirective: HistoryTransitionDirective? = null,
    val scoreChangesBySeat: Map<Int, Int> = emptyMap(),
    val winnerDetails: List<HistoryWinnerDetails> = emptyList(),
    val earlierWinnerSeats: List<Int> = emptyList(),
    val winningTile: HistoryTileReference? = null,
    val settlementStatusIdsBySeat: Map<Int, String> = emptyMap(),
    val paymentReasonsBySeat: Map<Int, List<SettlementPaymentReason>> = emptyMap(),
    val roundTotal: List<HistoryRoundTotalRow> = emptyList(),
)
