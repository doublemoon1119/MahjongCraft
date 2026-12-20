package com.doublemoon1119.mahjongcraft.format.persistence.history

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 分段呈現中的一段。
 *
 * @property result 相對前一段的差異或完整檢查點。
 * @property presentations 相對前一段呈現有變化的牌，依牌張識別碼索引。
 * @property sortedPlayerIds 這一段整理手牌的玩家識別碼。
 */
@Serializable
@SerialName("history_step_frame")
data class HistoryStepFramePersistenceDto(
    val result: HistoryTableResultPersistenceDto,
    val presentations: Map<String, HistoryTilePresentationPersistenceDto>,
    val sortedPlayerIds: List<String>,
)
