package com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryPendingEventTable
import org.jetbrains.exposed.v1.core.ResultRow

/**
 * 一筆尚未封存的權威歷史事件。
 *
 * @property matchId 整場對局的穩定識別碼。
 * @property sequence 該場內由權威 store 指派的單調序號。
 * @property roundNumber 事件發生時的局數。
 * @property occurredAtEpochMillis 事件的 UTC 毫秒時間戳。不決定事件順序。
 * @property payloadVersion 原始事件 DTO 的格式版本。
 * @property payload 原始事件的版本化 JSON。只保存在伺服器側。
 */
data class PendingHistoryRecord(
    val matchId: String,
    val sequence: Long,
    val roundNumber: Int,
    val occurredAtEpochMillis: Long,
    val payloadVersion: Int,
    val payload: String,
)

/**
 * 把待寫事件資料列轉成 [PendingHistoryRecord]。
 *
 * @return 對應的待寫事件資料。
 */
internal fun ResultRow.toPendingRecord(): PendingHistoryRecord = PendingHistoryRecord(
    matchId = this[HistoryPendingEventTable.matchId],
    sequence = this[HistoryPendingEventTable.sequence],
    roundNumber = this[HistoryPendingEventTable.roundNumber],
    occurredAtEpochMillis = this[HistoryPendingEventTable.occurredAtEpochMillis],
    payloadVersion = this[HistoryPendingEventTable.payloadVersion],
    payload = this[HistoryPendingEventTable.payload],
)
