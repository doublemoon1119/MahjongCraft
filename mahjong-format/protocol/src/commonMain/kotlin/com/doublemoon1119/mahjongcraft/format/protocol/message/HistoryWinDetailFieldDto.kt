package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 歷史胡牌詳情欄位 DTO。
 *
 * @property id 規則專屬欄位識別碼。
 * @property value 欄位值。
 */
@Serializable
@SerialName("history_win_detail_field")
data class HistoryWinDetailFieldDto(val id: String, val value: HistoryWinDetailValueDto)
