package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision

/** 這個記錄資格能否證明場次曾開始記錄：正在記錄，或開始記錄後才停止。 */
internal val HistoryRecordingDecision.provesRecording: Boolean
    get() = this == HistoryRecordingDecision.RECORDING ||
        this == HistoryRecordingDecision.STOPPED_CONFIG_DISABLED ||
        this == HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE ||
        this == HistoryRecordingDecision.STOPPED_TRANSFER_INTERRUPTED ||
        this == HistoryRecordingDecision.STOPPED_PRUNED ||
        this == HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED
