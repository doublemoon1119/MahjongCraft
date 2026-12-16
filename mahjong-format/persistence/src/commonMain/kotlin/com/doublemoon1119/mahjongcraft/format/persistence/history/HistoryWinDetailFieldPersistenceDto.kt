package com.doublemoon1119.mahjongcraft.format.persistence.history

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 單一胡牌詳情欄位的持久化表示。
 *
 * @property id 欄位識別碼。
 * @property value 欄位值。
 */
@Serializable
@SerialName("history_win_detail_field")
data class HistoryWinDetailFieldPersistenceDto(
    val id: String,
    val value: HistoryWinDetailValuePersistenceDto,
)
