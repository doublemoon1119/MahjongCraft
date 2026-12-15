package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryPolicy
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionPolicy

/**
 * 牌譜儲存使用的有效設定快照，與承載平台的設定檔格式無關。
 *
 * @property recording 哪些對局要記錄。
 * @property query 誰可以查詢已公開的牌譜。
 * @property retention 已結束紀錄的保留與清理政策。
 */
data class HistoryStorageSettings(
    val recording: HistoryRecordingPolicy,
    val query: HistoryQueryPolicy,
    val retention: HistoryRetentionPolicy,
)
