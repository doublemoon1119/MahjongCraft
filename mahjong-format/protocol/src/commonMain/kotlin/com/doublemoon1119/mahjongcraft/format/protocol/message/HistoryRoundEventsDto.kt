package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.format.protocol.model.TileFaceViewDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 單局事件資料 DTO。
 *
 * @property identity 對局與玩家識別資料。
 * @property roundNumber 局序號。
 * @property transactions 有界交易序列。
 * @property nextTransactionIndex 下一頁起點。
 * @property transactionCount 本局的交易總數，不受回傳範圍影響。
 * @property tileCatalog 回覆末端已宣告的牌目錄。
 */
@Serializable
@SerialName("history_round_events")
data class HistoryRoundEventsDto(
    val identity: HistoryReplayIdentityDto,
    val roundNumber: Int,
    val transactions: List<HistoryReplayTransactionDto>,
    val nextTransactionIndex: Int?,
    val transactionCount: Int,
    val tileCatalog: List<TileFaceViewDto>,
)
