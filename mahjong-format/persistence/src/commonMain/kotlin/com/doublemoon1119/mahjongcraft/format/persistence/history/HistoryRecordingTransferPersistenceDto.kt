package com.doublemoon1119.mahjongcraft.format.persistence.history

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * 未完成歷史轉移的持久化 metadata。
 *
 * @property venueId 來源場地 UUID 字串。
 * @property lastAcceptedBatch 最近確認的完整交易批次，每筆是尚未解碼的 [HistoryOutboxEventPersistenceDto]。
 *   還原時逐筆解碼，內容無法解碼不影響場地與完成旗標的還原。
 * @property matchCompleted 是否已有整場完成事實。
 */
@Serializable
@SerialName("history_recording_transfer")
data class HistoryRecordingTransferPersistenceDto(
    val venueId: String,
    val lastAcceptedBatch: List<JsonElement>,
    val matchCompleted: Boolean,
)
