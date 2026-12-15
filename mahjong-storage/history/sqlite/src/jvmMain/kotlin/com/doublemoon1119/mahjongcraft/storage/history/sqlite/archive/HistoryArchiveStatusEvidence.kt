package com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryArchiveStatus

/**
 * SQLite 與權威 outbox 合併後的單場保存證據。
 *
 * @property saved 是否已存在完整 Replay。
 * @property pruned 是否已由清理墓碑證明該場被移除。
 * @property pendingSqlEvents 是否仍有尚未封存的 SQLite 事件。
 * @property failed 是否有已確認的序號缺口或停止原因。
 * @property participantIds 已保存的參與者身分。
 */
internal data class HistoryArchiveStatusEvidence(
    val saved: Boolean,
    val pruned: Boolean,
    val pendingSqlEvents: Boolean,
    val failed: Boolean,
    val participantIds: Set<String>,
)

/**
 * 權威記錄狀態與 SQLite 證據的安全對外判定。
 *
 * @param decision 權威狀態保存的該場記錄決策。若已被清理則可為 null。
 * @param pendingOutbox 是否仍有權威待寫事件或進行中的轉移。
 * @param queryEnabled 目前伺服器是否允許歷史查詢。
 * @param authorized 呼叫者是否有權查詢該場。
 * @param active 是否仍存在權威 Game，或該場尚在權威轉移流程中而不可公開。
 * @return 可安全對外公開的保存狀態。
 */
internal fun HistoryArchiveStatusEvidence.toStatus(
    decision: HistoryRecordingDecision?,
    pendingOutbox: Boolean,
    queryEnabled: Boolean,
    authorized: Boolean,
    active: Boolean,
): HistoryArchiveStatus = when {
    !queryEnabled -> HistoryArchiveStatus.DISABLED
    !authorized -> HistoryArchiveStatus.DENIED
    decision == HistoryRecordingDecision.EXCLUDED_CONFIG_DISABLED ||
        decision == HistoryRecordingDecision.STOPPED_CONFIG_DISABLED -> HistoryArchiveStatus.DISABLED
    decision == HistoryRecordingDecision.EXCLUDED_AI ||
        decision == HistoryRecordingDecision.EXCLUDED_NO_OPENING ||
        decision == HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED -> HistoryArchiveStatus.EXCLUDED
    decision == HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE ||
        decision == HistoryRecordingDecision.STOPPED_TRANSFER_INTERRUPTED ||
        failed -> HistoryArchiveStatus.FAILED
    active -> HistoryArchiveStatus.PENDING
    saved -> HistoryArchiveStatus.SAVED
    pruned -> HistoryArchiveStatus.MISSING
    pendingOutbox || pendingSqlEvents -> HistoryArchiveStatus.PENDING
    else -> HistoryArchiveStatus.MISSING
}
