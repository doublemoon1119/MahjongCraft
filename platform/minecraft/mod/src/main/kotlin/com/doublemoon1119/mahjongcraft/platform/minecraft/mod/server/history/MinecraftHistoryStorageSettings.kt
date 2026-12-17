package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryPolicy
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionPolicy
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStorageSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftHistoryConfig

/**
 * 從有效設定建立不包含平台執行物件的保留政策。
 *
 * @return 設定值的不可變政策快照。
 */
fun MinecraftHistoryConfig.retentionPolicy(): HistoryRetentionPolicy = HistoryRetentionPolicy(
    includeInterruptedMatches = includeInterruptedMatches,
    maxMatches = maxMatches,
    retentionDuration = retention,
    maxDiskBytes = sqlite.maxDiskBytes,
)

/**
 * 從伺服器設定的牌譜區段建立牌譜儲存使用的設定快照。
 *
 * @return 記錄、查詢與保留政策。
 */
fun MinecraftHistoryConfig.storageSettings(): HistoryStorageSettings = HistoryStorageSettings(
    recording = HistoryRecordingPolicy(enabled, includeAiMatches),
    query = HistoryQueryPolicy(queryEnabled, allowAdminQuery),
    retention = retentionPolicy(),
)
