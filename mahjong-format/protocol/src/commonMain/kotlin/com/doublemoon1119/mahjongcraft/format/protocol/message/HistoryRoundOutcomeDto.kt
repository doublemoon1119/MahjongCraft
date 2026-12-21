package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Replay 局結算結果 DTO。
 *
 * @property reasonId 結算原因識別碼。
 * @property beneficiarySeats 受益玩家座位。
 * @property scoresBySeat 依座位索引排列的分數。
 * @property classification 局結算分類。
 * @property responsibleSeats 責任玩家座位。
 * @property transitionDirective 下一任莊家的類型 ID。整場完成事實為 null。
 * @property nextDealerSeat 規則指定的下一任莊家座位。其他類型為 null。
 * @property scoreChangesBySeat 該次結算相對於交易前的分數變化。
 * @property winnerDetails 各贏家的規則專屬詳情。
 * @property earlierWinnerSeats 局完成摘要之前，同局各次胡牌結算的贏家座位。其他結算為空。
 * @property winningTile 胡牌結算的和牌張索引，不論是否攤牌。其他結算或沒有和牌張時為 null。
 * @property settlementStatusIdsBySeat 規則自訂的玩家結算狀態，依座位索引。
 * @property paymentReasonsBySeat 各玩家因各原因收付的分數，依座位索引，原因依規則的結算順序排列。
 * @property roundTotal 整局合計事實的每位玩家，依座位順序排列。其他結算為空。
 */
@Serializable
@SerialName("history_round_outcome")
data class HistoryRoundOutcomeDto(
    val reasonId: String,
    val beneficiarySeats: List<Int>,
    val scoresBySeat: Map<Int, Int>,
    val classification: String?,
    val responsibleSeats: List<Int>,
    val transitionDirective: String?,
    val nextDealerSeat: Int?,
    val scoreChangesBySeat: Map<Int, Int>,
    val winnerDetails: List<HistoryWinnerDetailsDto>,
    val earlierWinnerSeats: List<Int>,
    val winningTile: Int?,
    val settlementStatusIdsBySeat: Map<Int, String>,
    val paymentReasonsBySeat: Map<Int, List<HistoryPaymentReasonDto>>,
    val roundTotal: List<HistoryRoundTotalRowDto>,
)
